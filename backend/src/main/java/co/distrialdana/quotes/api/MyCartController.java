package co.distrialdana.quotes.api;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.quotes.application.CartView;
import co.distrialdana.quotes.application.MyCart;
import co.distrialdana.quotes.application.QuoteView;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Mi carrito (07-api/contracts/07-quotes.yaml, HU-QUO-001 y HU-QUO-002). Solo clientes, y cada quien el suyo. */
@RestController
@RequestMapping("/api/v1/quotes/carts/me")
@PreAuthorize("hasRole('customer')")
class MyCartController {

	private final MyCart carts;

	MyCartController(MyCart carts) {
		this.carts = carts;
	}

	record BranchRequest(@NotNull(message = "Escoge una sucursal.") UUID customerId) {
	}

	/** Decimal a propósito: como entero, 1.5 se volvería 1 sin avisar. */
	record ItemRequest(@NotNull(message = "Escribe cuántas cajas.")
	@Min(value = 1, message = "Pide al menos una caja.")
	@Digits(integer = 9, fraction = 0, message = "Escribe un número entero de cajas.") BigDecimal boxes) {
	}

	record BranchBody(UUID customerId, int agencyId, String address, String municipalityName, boolean canReserve) {
	}

	record ItemBody(UUID presentationId, String reference, String productSlug, String productName, String shortName,
			int unitsPerBox, String imageUrl, int boxes, String status, int maxBoxes) {
	}

	record AdjustmentBody(UUID presentationId, String productName, int previousBoxes, int boxes) {
	}

	record CartBody(BranchBody branch, List<ItemBody> items, int totalBoxes, Instant reservationExpiresAt,
			Instant serverTime, List<AdjustmentBody> adjustments, String submitBlockedBy, int cancellationsLeftToday) {

		CartBody {
			items = List.copyOf(items);
			adjustments = List.copyOf(adjustments);
		}

		static CartBody of(CartView cart) {
			return new CartBody(
					cart.branch()
						.map(b -> new BranchBody(b.customerId(), b.agencyId(), b.address(), b.municipalityName(),
								b.canReserve()))
						.orElse(null),
					cart.lines()
						.stream()
						.map(line -> new ItemBody(line.stock().presentationId(), line.stock().reference(),
								line.stock().productSlug(), line.stock().productName(), line.stock().shortName(),
								line.stock().unitsPerBox(), line.stock().imageUrl(), line.boxes(),
								line.status().name().toLowerCase(Locale.ROOT), line.maxBoxes()))
						.toList(),
					cart.totalBoxes(), cart.reservedUntil().orElse(null), cart.serverTime(),
					cart.adjustments()
						.stream()
						.map(a -> new AdjustmentBody(a.adjustment().presentationId(), a.productName(),
								a.adjustment().previousBoxes(), a.adjustment().boxes()))
						.toList(),
					cart.submitBlock().map(block -> block.name().toLowerCase(Locale.ROOT)).orElse(null),
					cart.cancellationsLeftToday());
		}

	}

	@GetMapping
	CartBody see(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) {
		return body(carts.see(CurrentUser.id(jwt)), response);
	}

	@PutMapping("/branch")
	CartBody chooseBranch(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody BranchRequest request, HttpServletResponse response) {
		return body(carts.chooseBranch(CurrentUser.id(jwt), ifMatch, request.customerId()), response);
	}

	@DeleteMapping("/items")
	CartBody clear(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletResponse response) {
		return body(carts.clear(CurrentUser.id(jwt), ifMatch), response);
	}

	@PutMapping("/items/{presentationId}")
	CartBody putItem(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID presentationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ItemRequest request, HttpServletResponse response) {
		return body(carts.putItem(CurrentUser.id(jwt), ifMatch, presentationId, request.boxes().intValueExact()), response);
	}

	@DeleteMapping("/items/{presentationId}")
	CartBody removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID presentationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletResponse response) {
		return body(carts.removeItem(CurrentUser.id(jwt), ifMatch, presentationId), response);
	}

	@PostMapping("/reserve")
	CartBody reserve(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletResponse response) {
		return body(carts.reserveAgain(CurrentUser.id(jwt), ifMatch), response);
	}

	@PostMapping("/submit")
	ResponseEntity<QuoteBody> submit(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
		QuoteView quote = carts.submit(CurrentUser.id(jwt), ifMatch);
		return ResponseEntity.created(URI.create(QuotesController.BASE + "/" + quote.quote().quoteId()))
			.body(QuoteBody.forCustomer(quote));
	}

	/**
	 * El ETag es la versión del carrito, para el If-Match, y va directo en el encabezado: las cajas cambian sin que
	 * cambie la versión, así que no puede servir para responder 304.
	 */
	private static CartBody body(CartView cart, HttpServletResponse response) {
		response.setHeader(HttpHeaders.ETAG, "\"" + cart.version() + "\"");
		return CartBody.of(cart);
	}

}
