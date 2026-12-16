package co.distrialdana.catalog.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.catalog.domain.CartHold;
import co.distrialdana.catalog.domain.StockItem;

/**
 * Apartar las cajas de un carrito con bloqueo pesimista (ADR-012). Corre dentro de la transacción de quien llama, que
 * ya tiene bloqueado su carrito: así dos cambios del mismo carrito nunca llegan aquí a la vez.
 */
@Service
@PrimaryPort
public class CartReservations {

	/**
	 * @param wanted las cajas que quiere el carrito de cada presentación, todas
	 * @param changed las que acaban de cambiar: con la reserva vigente, solo esas se revisan contra el stock
	 */
	public record Request(UUID cartId, UUID userId, int agencyId, Map<UUID, Integer> wanted, Set<UUID> changed,
			Duration duration) {

		public Request {
			wanted = Map.copyOf(wanted);
			changed = Set.copyOf(changed);
		}

	}

	private final ReservationStore store;

	private final StockWatchers watchers;

	private final Clock clock;

	CartReservations(ReservationStore store, StockWatchers watchers, Clock clock) {
		this.store = store;
		this.watchers = watchers;
		this.clock = clock;
	}

	/**
	 * Aparta lo que se pueda y renueva el vencimiento de todo el carrito. Devuelve cuántas cajas quedaron de cada
	 * presentación revisada (cero si no había); las que siguen apartadas como estaban no salen. Lo que ya no está en el
	 * catálogo se suelta y tampoco sale.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Map<UUID, Integer> reserve(Request request) {
		CartHold held = store.held(request.cartId())
			.orElseGet(() -> new CartHold(request.agencyId(), Instant.EPOCH, Map.of()));
		Set<UUID> visible = store.visible(request.wanted().keySet());
		Set<UUID> allocate = held.toAllocate(request.agencyId(), visible, request.changed(), clock.instant());

		Set<UUID> inStock = inStock(request, held, allocate);
		store.lockStock(request.agencyId(), inStock);
		// La hora se mira después de bloquear: una reserva ajena que venció durante la espera ya no cuenta
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		boolean partial = allocate.size() < visible.size();
		if (partial && !held.isStillSafe(now)) {
			throw new PessimisticLockingFailureException("La reserva está por vencer después de esperar el stock");
		}
		Map<UUID, Integer> available = store.availableFor(request.cartId(), request.agencyId(), inStock, now);
		Map<UUID, Integer> granted = CartHold.allocate(allocate, request.wanted(),
				held.orOwn(available, request.agencyId(), now));

		Map<UUID, Integer> boxes = new HashMap<>();
		if (partial) {
			boxes.putAll(held.boxes());
			boxes.keySet().retainAll(visible);
		}
		boxes.putAll(granted);
		boxes.values().removeIf(count -> count == 0);
		CartHold renewed = new CartHold(request.agencyId(), now.plus(request.duration()), boxes);
		store.replace(request.cartId(), request.userId(), renewed, now);
		watchers.changed(held.changesTo(renewed, now));
		return Map.copyOf(granted);
	}

	/**
	 * Las que todavía tienen cajas, mirando sin bloquear. Lo agotado no hace fila: cuando muchos piden la última caja,
	 * cada uno en la fila ocupa una conexión a la base y la API se queda sin ellas. Aquí no se aparta nada; lo que sí
	 * tiene se vuelve a revisar con el stock bloqueado.
	 */
	private Set<UUID> inStock(Request request, CartHold held, Set<UUID> presentations) {
		Instant now = clock.instant();
		Map<UUID, Integer> seen = held.orOwn(
				store.availableFor(request.cartId(), request.agencyId(), presentations, now), request.agencyId(), now);
		return presentations.stream().filter(id -> seen.getOrDefault(id, 0) > 0).collect(Collectors.toSet());
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void release(UUID cartId) {
		watchers.changed(store.release(cartId));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void release(UUID cartId, UUID presentationId) {
		watchers.changed(store.release(cartId, presentationId));
	}

	/**
	 * Lo que el carrito tiene apartado pasa a la cotización y deja de vencer (HU-QUO-002). Las cajas disponibles no
	 * cambian, así que no hay nada que avisar.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void moveToReview(UUID cartId, UUID quoteId) {
		store.moveToReview(cartId, quoteId, clock.instant());
	}

	/**
	 * Lo que la cotización tenía apartado vuelve al carrito y vence en {@code duration}, como al armarlo (HU-QUO-005).
	 * Las cajas no se sueltan en ningún momento, así que lo disponible no cambia y no hay nada que avisar.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void moveToCart(UUID quoteId, UUID cartId, Duration duration) {
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		store.moveToCart(quoteId, cartId, now.plus(duration), now);
	}

	/**
	 * La cotización se volvió pedido: sus cajas apartadas pasan a vendidas. Lo disponible no cambia, porque ya no las
	 * contaba.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void sellQuote(UUID quoteId) {
		store.sellQuote(quoteId, clock.instant());
	}

	/** Suelta las cajas de una cotización que terminó sin pedido. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void releaseQuote(UUID quoteId) {
		watchers.changed(store.releaseQuote(quoteId));
	}

	/**
	 * Borra las reservas vencidas (RNF-CON-02) y avisa a quien mira esas cajas. Una vencida ya no contaba aunque siguiera
	 * en la tabla, así que esto solo limpia y avisa.
	 */
	@Transactional
	public int deleteExpired() {
		List<StockItem> freed = store.deleteExpired(clock.instant());
		watchers.changed(freed);
		return freed.size();
	}

}
