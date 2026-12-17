package co.distrialdana.quotes.api;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.api.MyCartController.CartBody;
import co.distrialdana.quotes.application.AdvisorQuotes;
import co.distrialdana.quotes.application.MyCart;
import co.distrialdana.quotes.application.MyOrders;
import co.distrialdana.quotes.application.MyQuotes;
import co.distrialdana.quotes.application.OrderView;
import co.distrialdana.quotes.application.QuoteView;
import co.distrialdana.quotes.domain.AdvisorCancelReason;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.QuotePricing.PriceLine;
import co.distrialdana.quotes.domain.QuoteStatus;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Las cotizaciones (07-api/contracts/07-quotes.yaml). El cliente ve y cancela las suyas (HU-QUO-006 y HU-QUO-007); el
 * asesor ve las pendientes de su agencia, las toma, las devuelve y les pone precios (HU-QUO-003); el administrador
 * solo mira.
 */
@RestController
@RequestMapping(QuotesController.BASE)
class QuotesController {

	static final String BASE = "/api/v1/quotes/quotes";

	private static final int MAX_PAGE_SIZE = 100;

	private static final String CUSTOMER = "ROLE_customer";

	private static final String ADVISOR = "ROLE_sales_advisor";

	private static final String ADMIN = "ROLE_admin";

	private final MyQuotes quotes;

	private final AdvisorQuotes advisors;

	private final MyOrders orders;

	private final MyCart carts;

	QuotesController(MyQuotes quotes, AdvisorQuotes advisors, MyOrders orders, MyCart carts) {
		this.carts = carts;
		this.quotes = quotes;
		this.advisors = advisors;
		this.orders = orders;
	}

	record ConfirmRequest(@NotNull(message = "Escoge cómo pagas.") String paymentMethod,
			@NotNull(message = "Escoge dónde lo recibes.") @Pattern(regexp = "registered_address|other_address",
					message = "Escoge la dirección registrada u otra.") String deliveryType,
			@Size(max = 200, message = "La dirección va hasta 200 caracteres.") String deliveryAddress,
			Integer deliveryMunicipalityId,
			@Size(max = 250, message = "La nota va hasta 250 caracteres.") String deliveryNote) {
	}

	record CancelRequest(@Pattern(regexp = "wrong_order|not_needed|slow_response|other",
			message = "Escoge uno de los motivos.") String motive,
			@Pattern(regexp = "customer_inactive|possible_false_order",
					message = "Escoge uno de los motivos.") String reason,
			@Size(max = 250, message = "La nota va hasta 250 caracteres.") String note) {
	}

	record PriceRequest(@NotEmpty(message = "Pon el precio de cada producto.") List<@Valid PriceItem> items) {

		PriceRequest {
			items = items == null ? null : List.copyOf(items);
		}

	}

	record PriceItem(@NotNull(message = "Falta el renglón.") Long quoteItemId,
			@NotNull(message = "Falta el precio.") String pricePerBox) {
	}

	record SummaryBody(UUID quoteId, String quoteNumber, String status, QuoteBody.BranchBody branch, int totalBoxes,
			int totalItems, int agencyId, String customerName, String totalAmount, UUID orderId, String orderNumber,
			Instant requestedAt, Instant reviewExpiresAt, Instant offerExpiresAt) {

		static SummaryBody of(QuoteView view) {
			return new SummaryBody(view.quote().quoteId(), view.quote().number(), QuoteBody.status(view.quote()),
					QuoteBody.BranchBody.of(view), view.quote().totalBoxes(), view.quote().items().size(),
					view.quote().agencyId(), view.branch().businessName(), QuoteBody.total(view.quote()),
					QuoteBody.orderId(view), QuoteBody.orderNumber(view), view.quote().requestedAt(),
					view.quote().deadlines().reviewExpiresAt(), view.quote().deadlines().offerExpiresAt());
		}

	}

	record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	record PageBody(List<SummaryBody> items, PageInfo page) {

		PageBody {
			items = List.copyOf(items);
		}

	}

	/** El cliente, las suyas; el personal escoge con {@code view}. */
	@GetMapping
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor', 'admin')")
	PageBody list(Authentication auth, @RequestParam(required = false) String status,
			@RequestParam(required = false) String view, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		UUID userId = userId(auth);
		QuoteView.Page found;
		if (has(auth, CUSTOMER)) {
			if (view != null) {
				throw forbidden("Las vistas pending y mine son del personal.");
			}
			found = quotes.list(userId, status(status), page, size);
		}
		else if (view == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "view_required", "Escoge qué lista",
					"Envía view=pending o view=mine.");
		}
		else if ("pending".equals(view)) {
			found = advisors.pending(userId, has(auth, ADMIN), page, size);
		}
		else if ("mine".equals(view) && has(auth, ADVISOR)) {
			found = advisors.mine(userId, page, size);
		}
		else if ("mine".equals(view)) {
			throw forbidden("Solo los asesores toman cotizaciones.");
		}
		else {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_view", "Lista no válida",
					"view va con pending o mine.");
		}
		return new PageBody(found.items().stream().map(SummaryBody::of).toList(),
				new PageInfo(page, size, found.total(), (found.total() + size - 1) / size));
	}

	@GetMapping("/{quoteId}")
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor', 'admin')")
	QuoteBody see(Authentication auth, @PathVariable UUID quoteId, HttpServletResponse response) {
		UUID userId = userId(auth);
		return has(auth, CUSTOMER) ? customerBody(quotes.see(userId, quoteId), response)
				: staffBody(advisors.see(userId, has(auth, ADMIN), quoteId), response);
	}

	/** El cliente, con {@code motive} si quiere; el asesor que la tomó, con {@code reason} (HU-QUO-014). */
	@PostMapping("/{quoteId}/cancel")
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor')")
	QuoteBody cancel(Authentication auth, @PathVariable UUID quoteId,
			@Valid @RequestBody(required = false) CancelRequest request, HttpServletResponse response) {
		CancelRequest sent = request == null ? new CancelRequest(null, null, null) : request;
		if (has(auth, CUSTOMER)) {
			if (sent.reason() != null || sent.note() != null) {
				throw invalid("El motivo del asesor y la nota no van en la cancelación del cliente.");
			}
			CancelMotive motive = sent.motive() == null ? null
					: CancelMotive.valueOf(sent.motive().toUpperCase(Locale.ROOT));
			return customerBody(quotes.cancel(userId(auth), quoteId, motive), response);
		}
		if (sent.reason() == null || sent.motive() != null) {
			throw invalid("Escoge un motivo: el cliente no respondió o posible orden falsa.");
		}
		AdvisorCancelReason reason = AdvisorCancelReason.valueOf(sent.reason().toUpperCase(Locale.ROOT));
		String note = sent.note() == null || sent.note().isBlank() ? null : sent.note().strip();
		if (note != null && reason != AdvisorCancelReason.POSSIBLE_FALSE_ORDER) {
			throw invalid("La nota solo va con posible orden falsa.");
		}
		return staffBody(advisors.cancel(userId(auth), quoteId, reason, note), response);
	}

	/**
	 * El cliente la devuelve a su carrito para ajustar las cantidades (HU-QUO-005). Responde el carrito, con su versión en
	 * el ETag para el siguiente cambio.
	 */
	@PostMapping("/{quoteId}/return-to-cart")
	@PreAuthorize("hasRole('customer')")
	CartBody returnToCart(Authentication auth, @PathVariable UUID quoteId, HttpServletResponse response) {
		var cart = carts.returnQuote(userId(auth), quoteId);
		response.setHeader(HttpHeaders.ETAG, "\"" + cart.version() + "\"");
		return CartBody.of(cart);
	}

	/** El cliente la confirma como pedido (HU-QUO-004). */
	@PostMapping("/{quoteId}/confirm")
	@PreAuthorize("hasRole('customer')")
	ResponseEntity<OrderBody> confirm(Authentication auth, @PathVariable UUID quoteId,
			@Valid @RequestBody ConfirmRequest request) {
		OrderView order = orders.confirm(userId(auth), quoteId,
				new MyOrders.Confirmation(request.paymentMethod(), "other_address".equals(request.deliveryType()),
						request.deliveryAddress(), request.deliveryMunicipalityId(), request.deliveryNote()));
		return ResponseEntity.created(URI.create(OrdersController.ORDERS + "/" + order.order().orderId()))
			.eTag("\"" + order.order().version() + "\"")
			.body(OrderBody.of(order));
	}

	@PostMapping("/{quoteId}/take")
	@PreAuthorize("hasRole('sales_advisor')")
	QuoteBody take(Authentication auth, @PathVariable UUID quoteId, HttpServletResponse response) {
		return staffBody(advisors.take(userId(auth), quoteId), response);
	}

	@PostMapping("/{quoteId}/release")
	@PreAuthorize("hasRole('sales_advisor')")
	QuoteBody release(Authentication auth, @PathVariable UUID quoteId, HttpServletResponse response) {
		return staffBody(advisors.release(userId(auth), quoteId), response);
	}

	@PostMapping("/{quoteId}/price")
	@PreAuthorize("hasRole('sales_advisor')")
	QuoteBody price(Authentication auth, @PathVariable UUID quoteId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody PriceRequest request, HttpServletResponse response) {
		List<PriceLine> lines = request.items()
			.stream()
			.map(item -> new PriceLine(item.quoteItemId(), amount(item.pricePerBox())))
			.toList();
		return staffBody(advisors.price(userId(auth), quoteId, ifMatch, lines), response);
	}

	private static BigDecimal amount(String text) {
		try {
			return new BigDecimal(text.strip());
		}
		catch (NumberFormatException ex) {
			throw AdvisorQuotes.invalidPrices("Los precios van en números, por ejemplo 45000.00.");
		}
	}

	private static QuoteBody staffBody(QuoteView view, HttpServletResponse response) {
		response.setHeader(HttpHeaders.ETAG, etag(view));
		return QuoteBody.forStaff(view);
	}

	private static QuoteBody customerBody(QuoteView view, HttpServletResponse response) {
		response.setHeader(HttpHeaders.ETAG, etag(view));
		return QuoteBody.forCustomer(view);
	}

	private static String etag(QuoteView view) {
		return "\"" + view.quote().version() + "\"";
	}

	static UUID userId(Authentication auth) {
		if (!(auth.getPrincipal() instanceof Jwt jwt)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return CurrentUser.id(jwt);
	}

	static boolean has(Authentication auth, String authority) {
		return auth.getAuthorities().stream().anyMatch(granted -> authority.equals(granted.getAuthority()));
	}

	private static ApiException invalid(String detail) {
		return new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "Revisa los datos", detail);
	}

	private static ApiException forbidden(String detail) {
		return new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso", detail);
	}

	private static QuoteStatus status(String code) {
		if (code == null) {
			return null;
		}
		for (QuoteStatus status : QuoteStatus.values()) {
			if (status.name().toLowerCase(Locale.ROOT).equals(code)) {
				return status;
			}
		}
		throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_status", "Estado no válido",
				"Ese estado de cotización no existe.");
	}

}
