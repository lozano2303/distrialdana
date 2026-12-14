package co.distrialdana.catalog.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Lo que un carrito tiene apartado en una agencia hasta {@code expiresAt} (12-ux-ui/cart.md). Todas las reservas de un
 * carrito son de la misma agencia y vencen juntas.
 */
public record CartHold(int agencyId, Instant expiresAt, Map<UUID, Integer> boxes) {

	/**
	 * Si a una reserva le queda menos que esto, se trata como vencida: se vuelve a bloquear y a revisar todo el stock
	 * del carrito. Sin este margen, podría vencer mientras se renueva y otro cliente tomaría las mismas cajas. Tiene que
	 * ser mayor que lo que se espera por un bloqueo.
	 */
	public static final Duration RENEWAL_MARGIN = Duration.ofSeconds(10);

	public CartHold {
		boxes = Map.copyOf(boxes);
	}

	/** Si se puede renovar sin volver a revisar el stock: es de esa agencia y todavía le queda tiempo. */
	public boolean isRenewable(int agency, Instant now) {
		return agencyId == agency && !boxes.isEmpty() && expiresAt.minus(RENEWAL_MARGIN).isAfter(now);
	}

	/**
	 * Después de esperar los bloqueos, si todavía alcanza el tiempo para renovar lo que no se revisó. Cada bloqueo tiene
	 * su propia espera, así que varias seguidas pueden gastarse el margen.
	 */
	public boolean isStillSafe(Instant now) {
		return expiresAt.minus(RENEWAL_MARGIN.dividedBy(2)).isAfter(now);
	}

	/**
	 * Las cajas que puede tener el carrito: las que nadie más tiene o, si la reserva está vigente, al menos las que ya
	 * tenía. Así, si la importación baja el stock, lo apartado se respeta.
	 */
	public Map<UUID, Integer> orOwn(Map<UUID, Integer> available, int agency, Instant now) {
		Map<UUID, Integer> most = new HashMap<>(available);
		if (agencyId == agency && expiresAt.isAfter(now)) {
			boxes.forEach((id, own) -> most.merge(id, own, Math::max));
		}
		return most;
	}

	/**
	 * De qué presentaciones cambian las cajas apartadas al pasar de esta reserva a {@code next}: es lo que hay que avisar
	 * a quien las mira. Renovar con las mismas cajas no cambia nada. Una vencida cambia completa, porque el worker ya no
	 * la encuentra para avisar que se liberó.
	 */
	public Set<StockItem> changesTo(CartHold next, Instant now) {
		Set<StockItem> changes = new HashSet<>(items());
		changes.addAll(next.items());
		if (agencyId == next.agencyId && expiresAt.isAfter(now)) {
			changes.removeIf(item -> Objects.equals(boxes.get(item.presentationId()),
					next.boxes.get(item.presentationId())));
		}
		return changes;
	}

	private Set<StockItem> items() {
		return boxes.keySet().stream().map(id -> new StockItem(agencyId, id)).collect(Collectors.toSet());
	}

	/**
	 * Qué presentaciones hay que revisar contra el stock: solo lo que cambió, si la reserva se puede renovar; si no, todo
	 * el carrito.
	 */
	public Set<UUID> toAllocate(int agency, Set<UUID> wanted, Set<UUID> changed, Instant now) {
		Set<UUID> allocate = new LinkedHashSet<>(wanted);
		if (isRenewable(agency, now)) {
			allocate.retainAll(changed);
		}
		return allocate;
	}

	/**
	 * Cuántas cajas le quedan al carrito de cada presentación revisada: las que quiere, sin pasar de las que hay.
	 *
	 * @param available las cajas de la agencia que ningún otro carrito ni cotización tiene
	 */
	public static Map<UUID, Integer> allocate(Set<UUID> presentations, Map<UUID, Integer> wanted,
			Map<UUID, Integer> available) {
		Map<UUID, Integer> granted = new HashMap<>();
		presentations.forEach(id -> granted.put(id,
				Math.min(wanted.getOrDefault(id, 0), Math.max(0, available.getOrDefault(id, 0)))));
		return granted;
	}

}
