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
import co.distrialdana.quotes.application.QuoteStore.NewItem;
import co.distrialdana.quotes.domain.Adjustment;
import co.distrialdana.quotes.domain.Branch;
import co.distrialdana.quotes.domain.QuoteItem;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.Cart;
import co.distrialdana.quotes.domain.CartLimits;
import co.distrialdana.quotes.domain.CartRuleBroken;
import co.distrialdana.quotes.domain.LineStatus;
import co.distrialdana.quotes.domain.QuoteActivity;
import co.distrialdana.quotes.domain.StockLine;
import co.distrialdana.quotes.domain.SubmitBlock;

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

	private final MyQuotes quotes;

	private final CartWatchers watchers;

	private final RateLimiter limiter;

	private final Clock clock;

	private final CartLimits limits;

	private final Duration reservation;

	MyCart(CartStore carts, CustomerBranches branches, Stock stock, MyQuotes quotes, CartWatchers watchers,
			RateLimiter limiter, Clock clock,
			@Value("${distrialdana.cart.max-boxes-per-presentation}") int maxBoxes,
			@Value("${distrialdana.cart.max-products}") int maxProducts,
			@Value("${distrialdana.cart.reservation}") Duration reservation) {
		this.carts = carts;
		this.branches = branches;
		this.stock = stock;
		this.quotes = quotes;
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
		return view(cart, cart.branch(branches.of(userId)), List.of(), cart.version(),
				quotes.activity(userId));
	}

	@Transactional
	public CartView putItem(UUID userId, String ifMatch, UUID presentationId, int boxes) {
		Cart cart = open(userId, ifMatch);
		Branch branch = branchThatCanReserve(cart, branches.of(userId));
		if (!stock.isInCatalog(presentationId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "presentation_not_found", "Ya no está disponible",
					"Este producto no está en el catálogo.");
		}
		int quoted = quotes.activity(userId).boxesOf(presentationId);
		try {
			cart.put(presentationId, boxes, limits.minusQuoted(quoted));
		}
		catch (CartRuleBroken broken) {
			throw rejected(broken, quoted);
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
			throw rejected(broken, 0);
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

	/**
	 * Lo envía para cotizar (HU-QUO-002): renueva la reserva de todo y la pasa a la cotización, o no cambia nada. El
	 * carrito queda vacío, con su sucursal.
	 */
	@Transactional
	public QuoteView submit(UUID userId, String ifMatch) {
		Cart cart = open(userId, ifMatch);
		if (cart.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "cart_empty", "Tu carrito está vacío",
					"Agrega productos antes de solicitar la cotización.");
		}
		Branch branch = branchThatCanReserve(cart, branches.of(userId));
		quotes.activity(userId).block(quotes.limits()).ifPresent(block -> {
			throw blocked(block);
		});
		reserve(userId, cart, branch, notFullyReserved(cart, lines(cart, branch.agencyId())));
		// La reserva deja por fuera, sin avisar, lo agotado y lo que salió del catálogo: se revisa cómo quedó cada uno
		Map<UUID, StockLine> ready = lines(cart, branch.agencyId());
		if (!notFullyReserved(cart, ready).isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "cart_not_available", "Algunas cajas ya no están",
					"Revisa tu carrito y vuelve a enviarlo.");
		}
		List<NewItem> items = cart.items()
			.entrySet()
			.stream()
			.map(item -> new NewItem(ready.get(item.getKey()), item.getValue()))
			.toList();
		QuoteView quote = quotes.create(userId, cart.cartId(), branch, items);
		cart.clear();
		cart.choose(branch);
		carts.save(cart, clock.instant());
		watchers.changed(userId, cart.version() + 1);
		return quote;
	}

	/**
	 * Devuelve una cotización abierta al carrito para ajustar las cantidades (HU-QUO-005, 12-ux-ui/quote-adjust.md). Solo
	 * con el carrito vacío: queda con la sucursal y las cajas de la cotización, apartadas otra vez por el tiempo de la
	 * reserva, sin soltarlas. Bloquea primero el carrito y después la cotización, como al enviarla. Si algo se rechaza,
	 * todo queda como estaba.
	 */
	@Transactional
	public CartView returnQuote(UUID userId, UUID quoteId) {
		limiter.check(CHANGES_PER_USER, userId.toString());
		Cart cart = carts.lockOrCreate(userId);
		Quote quote = quotes.lockToReturn(userId, quoteId);
		if (!cart.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "cart_not_empty", "Tu carrito tiene productos",
					"Envíalo o vacíalo para ajustar esta cotización.");
		}
		List<Branch> all = branches.of(userId);
		requireApproved(all);
		Branch branch = all.stream()
			.filter(candidate -> candidate.customerId().equals(quote.customerId()))
			.findFirst()
			.orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "branch_cannot_reserve",
					"Esta sucursal no puede pedir", "Esta sucursal ya no es de tu negocio. Escríbele a tu asesor."));
		cart.choose(branch);
		branchThatCanReserve(cart, all);
		for (QuoteItem item : quote.items()) {
			try {
				// Ya cupo al enviarla, y lo que tiene en las demás cotizaciones no cambió
				cart.put(item.presentationId(), item.boxes(), limits);
			}
			catch (CartRuleBroken broken) {
				throw rejected(broken, 0);
			}
		}
		quotes.returnToCart(userId, quote, cart.cartId(), reservation);
		return save(userId, cart, Optional.of(branch), List.of());
	}

	/** Lo del carrito que no está en el catálogo o no tiene apartadas todas sus cajas. */
	private static Set<UUID> notFullyReserved(Cart cart, Map<UUID, StockLine> lines) {
		return cart.items().entrySet().stream().filter(item -> {
			StockLine line = lines.get(item.getKey());
			return line == null || !line.visible() || line.reservedBoxes() != item.getValue();
		}).map(Map.Entry::getKey).collect(Collectors.toSet());
	}

	private ApiException blocked(SubmitBlock block) {
		return switch (block) {
			case OPEN_QUOTES_LIMIT -> new ApiException(HttpStatus.CONFLICT, "open_quotes_limit",
					"Ya tienes cotizaciones abiertas", "Puedes tener hasta " + quotes.limits().maxOpen()
							+ " abiertas. Cuando una termine, puedes enviar otra.");
			case DAILY_CANCELLATIONS_LIMIT -> new ApiException(HttpStatus.CONFLICT, "daily_cancellations_limit",
					"Llegaste al límite de cancelaciones de hoy",
					"Mañana puedes enviar otra solicitud. Si es urgente, escríbele a tu asesor.");
		};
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
			throw new ApiException(HttpStatus.CONFLICT, "branch_cannot_reserve",
					block == Branch.Block.SUSPENDED ? "Tu cuenta no puede pedir" : "Esta sucursal no puede pedir",
					switch (block) {
						case DISABLED -> "Esta sucursal está deshabilitada. Escríbele a tu asesor.";
						case INACTIVE -> "Esta sucursal está inactiva. Escríbele a tu asesor.";
						case SUSPENDED -> "Tu cuenta no puede apartar cajas por ahora. Escríbele a tu asesor.";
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

	/** @param quoted las cajas de ese producto que ya tiene en cotizaciones abiertas */
	private ApiException rejected(CartRuleBroken broken, int quoted) {
		return switch (broken.rule()) {
			case BOX_LIMIT -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "box_limit_exceeded",
					"Pasaste el máximo de cajas",
					quoted == 0
							? "Puedes pedir hasta " + limits.maxBoxes()
									+ " cajas de este producto. Si necesitas más, escríbele a tu asesor."
							: "Puedes tener hasta " + limits.maxBoxes() + " cajas de este producto y ya tienes " + quoted
									+ " en tus cotizaciones. Te quedan " + limits.minusQuoted(quoted).maxBoxes() + ".")
				.with("maxBoxes", limits.maxBoxes())
				.with("boxesInQuotes", quoted);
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
		return view(cart, branch, adjustments, version, quotes.activity(userId));
	}

	private Map<UUID, StockLine> lines(Cart cart, Integer agencyId) {
		return stock.lines(cart.cartId(), agencyId, cart.items().keySet())
			.stream()
			.collect(Collectors.toMap(StockLine::presentationId, Function.identity()));
	}

	private CartView view(Cart cart, Optional<Branch> branch, List<Adjustment> adjustments, long version,
			QuoteActivity activity) {
		Integer agencyId = branch.map(Branch::agencyId).orElse(null);
		Map<UUID, StockLine> known = lines(cart, agencyId);
		List<Line> lines = cart.items()
			.entrySet()
			.stream()
			.filter(item -> known.containsKey(item.getKey()))
			.map(item -> {
				StockLine line = known.get(item.getKey());
				return new Line(line, item.getValue(), line.status(agencyId),
						line.maxBoxes(limits.minusQuoted(activity.boxesOf(item.getKey()))));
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
				named, version, activity.block(quotes.limits()), activity.cancellationsLeft(quotes.limits()));
	}

}
