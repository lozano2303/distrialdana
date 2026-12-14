package co.distrialdana.quotes.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;
import co.distrialdana.quotes.application.CartView.Line;
import co.distrialdana.quotes.application.CartView.NamedAdjustment;
import co.distrialdana.quotes.domain.Adjustment;
import co.distrialdana.quotes.domain.Branch;
import co.distrialdana.quotes.domain.Cart;
import co.distrialdana.quotes.domain.CartLimits;
import co.distrialdana.quotes.domain.CartRuleBroken;
import co.distrialdana.quotes.domain.LineStatus;
import co.distrialdana.quotes.domain.StockLine;

/**
 * Mi carrito (HU-QUO-001, 12-ux-ui/cart.md). Cada cambio, en una sola transacción: bloquea el carrito, revisa que la
 * sucursal pueda pedir, aparta las cajas y guarda. Si algo se rechaza, todo queda como estaba.
 */
@Service
@PrimaryPort
public class MyCart {

	static final RateLimit CHANGES_PER_USER = new RateLimit("cart-user", 60, Duration.ofMinutes(1));

	private final CartStore carts;

	private final CustomerBranches branches;

	private final Stock stock;

	private final CartWatchers watchers;

	private final RateLimiter limiter;

	private final Clock clock;

	private final CartLimits limits;

	private final Duration reservation;

	MyCart(CartStore carts, CustomerBranches branches, Stock stock, CartWatchers watchers, RateLimiter limiter,
			Clock clock,
			@Value("${distrialdana.cart.max-boxes-per-presentation}") int maxBoxes,
			@Value("${distrialdana.cart.max-products}") int maxProducts,
			@Value("${distrialdana.cart.reservation}") Duration reservation) {
		this.carts = carts;
		this.branches = branches;
		this.stock = stock;
		this.watchers = watchers;
		this.limiter = limiter;
		this.clock = clock;
		this.limits = new CartLimits(maxBoxes, maxProducts);
		this.reservation = reservation;
	}

	/** Consultarlo no crea el carrito ni renueva la reserva. */
	@Transactional(readOnly = true)
	public CartView see(UUID userId) {
		// Sin carrito todavía: uno vacío que no se guarda
		Cart cart = carts.find(userId).orElseGet(() -> new Cart(UUID.randomUUID(), null, Map.of(), 0));
		return view(cart, cart.branch(branches.of(userId)), List.of(), cart.version());
	}

	@Transactional
	public CartView putItem(UUID userId, String ifMatch, UUID presentationId, int boxes) {
		Cart cart = open(userId, ifMatch);
		Branch branch = branchThatCanReserve(cart, branches.of(userId));
		if (!stock.isInCatalog(presentationId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "presentation_not_found", "Ya no está disponible",
					"Este producto no está en el catálogo.");
		}
		try {
			cart.put(presentationId, boxes, limits);
		}
		catch (CartRuleBroken broken) {
			throw rejected(broken);
		}
		Map<UUID, Integer> granted = reserve(userId, cart, branch, Set.of(presentationId));
		int available = granted.getOrDefault(presentationId, 0);
		if (available < boxes) {
			throw notEnough(available);
		}
		return save(userId, cart, branch, granted);
	}

	/** Se puede quitar aunque la sucursal ya no pueda pedir; en ese caso, lo demás no se renueva. */
	@Transactional
	public CartView removeItem(UUID userId, String ifMatch, UUID presentationId) {
		Cart cart = open(userId, ifMatch);
		try {
			cart.remove(presentationId);
		}
		catch (CartRuleBroken broken) {
			throw rejected(broken);
		}
		Optional<Branch> branch = cart.branch(branches.of(userId));
		stock.release(cart.cartId(), presentationId);
		if (cart.isEmpty() || branch.isEmpty() || !branch.get().canReserve()) {
			return save(userId, cart, branch, List.of());
		}
		return save(userId, cart, branch.get(), reserve(userId, cart, branch.get(), Set.of()));
	}

	@Transactional
	public CartView clear(UUID userId, String ifMatch) {
		Cart cart = open(userId, ifMatch);
		cart.clear();
		stock.release(cart.cartId());
		return save(userId, cart, cart.branch(branches.of(userId)), List.of());
	}

	/** Si la nueva es de otra agencia, las cajas se sueltan en una y se apartan en la otra, en un solo paso. */
	@Transactional
	public CartView chooseBranch(UUID userId, String ifMatch, UUID customerId) {
		Cart cart = open(userId, ifMatch);
		List<Branch> all = branches.of(userId);
		requireApproved(all);
		cart.choose(all.stream()
			.filter(branch -> branch.customerId().equals(customerId))
			.findFirst()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "branch_not_found", "La sucursal no existe",
					"Esa sucursal no es de tu negocio.")));
		Branch branch = branchThatCanReserve(cart, all);
		return save(userId, cart, branch, reserve(userId, cart, branch, Set.of()));
	}

	/** Aparta otra vez lo que haya de cada producto, también lo que antes no alcanzó. */
	@Transactional
	public CartView reserveAgain(UUID userId, String ifMatch) {
		Cart cart = open(userId, ifMatch);
		Branch branch = branchThatCanReserve(cart, branches.of(userId));
		return save(userId, cart, branch, reserve(userId, cart, branch, cart.items().keySet()));
	}

	/** El carrito bloqueado, si quien lo cambia vio la última versión. */
	private Cart open(UUID userId, String ifMatch) {
		limiter.check(CHANGES_PER_USER, userId.toString());
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta el If-Match",
					"Envía el encabezado If-Match con el ETag que devolvió GET /carts/me.");
		}
		Cart cart = carts.lockOrCreate(userId);
		String tag = ifMatch.strip();
		if (tag.startsWith("W/")) {
			tag = tag.substring(2);
		}
		if (!tag.equals("\"" + cart.version() + "\"")) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Tu carrito cambió",
					"Cambió en otra pestaña o en otro equipo. Vuelve a cargarlo e inténtalo de nuevo.");
		}
		return cart;
	}

	private static void requireApproved(List<Branch> branches) {
		if (branches.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "registration_not_approved", "Tu negocio no está aprobado",
					"Para pedir necesitas registrar tu negocio y que lo aprobemos.");
		}
	}

	private static Branch branchThatCanReserve(Cart cart, List<Branch> branches) {
		requireApproved(branches);
		Optional<Branch> chosen = cart.branch(branches);
		if (chosen.isEmpty() && branches.stream().anyMatch(Branch::canReserve)) {
			throw new ApiException(HttpStatus.CONFLICT, "branch_required", "Escoge una sucursal",
					"Escoge para qué sucursal es el pedido.");
		}
		Branch branch = chosen.orElseGet(branches::getFirst);
		branch.block().ifPresent(block -> {
			throw new ApiException(HttpStatus.CONFLICT, "branch_cannot_reserve", "Esta sucursal no puede pedir",
					switch (block) {
						case DISABLED -> "Esta sucursal está deshabilitada. Escríbele a tu asesor.";
						case INACTIVE -> "Esta sucursal está inactiva. Escríbele a tu asesor.";
						case SUSPENDED -> "Esta sucursal tiene las reservas suspendidas. Escríbele a tu asesor.";
					});
		});
		return branch;
	}

	private static ApiException notEnough(int available) {
		String detail = switch (available) {
			case 0 -> "Ya no quedan cajas de este producto en tu agencia.";
			case 1 -> "Solo queda 1 caja de este producto en tu agencia.";
			default -> "Solo quedan " + available + " cajas de este producto en tu agencia.";
		};
		return new ApiException(HttpStatus.CONFLICT, "stock_not_available", "No alcanzan las cajas", detail)
			.with("availableBoxes", available);
	}

	private ApiException rejected(CartRuleBroken broken) {
		return switch (broken.rule()) {
			case BOX_LIMIT -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "box_limit_exceeded",
					"Pasaste el máximo de cajas",
					"Puedes pedir hasta " + limits.maxBoxes()
							+ " cajas de este producto. Si necesitas más, escríbele a tu asesor.")
				.with("maxBoxes", limits.maxBoxes());
			case TOO_MANY_PRODUCTS -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "cart_full",
					"El carrito está lleno", "Caben hasta " + limits.maxProducts() + " productos distintos.");
			case NOT_IN_CART -> new ApiException(HttpStatus.NOT_FOUND, "cart_item_not_found",
					"No está en tu carrito", "Ese producto ya no está en tu carrito.");
		};
	}

	private Map<UUID, Integer> reserve(UUID userId, Cart cart, Branch branch, Set<UUID> changed) {
		return stock.reserve(cart.cartId(), userId, branch.agencyId(), cart.items(), changed, reservation);
	}

	private CartView save(UUID userId, Cart cart, Branch branch, Map<UUID, Integer> granted) {
		return save(userId, cart, Optional.of(branch), cart.adjustTo(granted));
	}

	private CartView save(UUID userId, Cart cart, Optional<Branch> branch, List<Adjustment> adjustments) {
		// La única que podía pedir queda escogida: si después le aprueban otra, el carrito no pierde la suya
		branch.ifPresent(cart::choose);
		carts.save(cart, clock.instant());
		long version = cart.version() + 1;
		watchers.changed(userId, version);
		return view(cart, branch, adjustments, version);
	}

	private CartView view(Cart cart, Optional<Branch> branch, List<Adjustment> adjustments, long version) {
		Integer agencyId = branch.map(Branch::agencyId).orElse(null);
		Map<UUID, StockLine> known = stock.lines(cart.cartId(), agencyId, cart.items().keySet())
			.stream()
			.collect(Collectors.toMap(StockLine::presentationId, Function.identity()));
		List<Line> lines = cart.items()
			.entrySet()
			.stream()
			.filter(item -> known.containsKey(item.getKey()))
			.map(item -> {
				StockLine line = known.get(item.getKey());
				return new Line(line, item.getValue(), line.status(agencyId), line.maxBoxes(limits));
			})
			.toList();
		int totalBoxes = lines.stream().filter(line -> line.status().counts()).mapToInt(Line::boxes).sum();
		Optional<Instant> reservedUntil = lines.stream()
			.filter(line -> line.status() == LineStatus.RESERVED)
			.map(line -> line.stock().reservedUntil())
			.min(Comparator.naturalOrder());
		List<NamedAdjustment> named = adjustments.stream()
			.map(adjustment -> new NamedAdjustment(adjustment, known.get(adjustment.presentationId()).productName()))
			.toList();
		// PostgreSQL guarda microsegundos: con la misma precisión, el contador da justo
		return new CartView(branch, lines, totalBoxes, reservedUntil, clock.instant().truncatedTo(ChronoUnit.MICROS),
				named, version);
	}

}
