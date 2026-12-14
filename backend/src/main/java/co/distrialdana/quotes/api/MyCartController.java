package co.distrialdana.quotes.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.application.CartView;
import co.distrialdana.quotes.application.MyCart;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Mi carrito (07-api/contracts/07-quotes.yaml, HU-QUO-001). Solo clientes, y cada quien el suyo. */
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
			Instant serverTime, List<AdjustmentBody> adjustments) {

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
						.toList());
		}

	}

	@GetMapping
	CartBody see(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) {
		return body(carts.see(userId(jwt)), response);
	}

	@PutMapping("/branch")
	CartBody chooseBranch(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody BranchRequest request, HttpServletResponse response) {
		return body(carts.chooseBranch(userId(jwt), ifMatch, request.customerId()), response);
	}

	@DeleteMapping("/items")
	CartBody clear(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletResponse response) {
		return body(carts.clear(userId(jwt), ifMatch), response);
	}

	@PutMapping("/items/{presentationId}")
	CartBody putItem(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID presentationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ItemRequest request, HttpServletResponse response) {
		return body(carts.putItem(userId(jwt), ifMatch, presentationId, request.boxes().intValueExact()), response);
	}

	@DeleteMapping("/items/{presentationId}")
	CartBody removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID presentationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletResponse response) {
		return body(carts.removeItem(userId(jwt), ifMatch, presentationId), response);
	}

	@PostMapping("/reserve")
	CartBody reserve(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletResponse response) {
		return body(carts.reserveAgain(userId(jwt), ifMatch), response);
	}

	/**
	 * El ETag es la versión del carrito, para el If-Match, y va directo en el encabezado: las cajas cambian sin que
	 * cambie la versión, así que no puede servir para responder 304.
	 */
	private static CartBody body(CartView cart, HttpServletResponse response) {
		response.setHeader(HttpHeaders.ETAG, "\"" + cart.version() + "\"");
		return CartBody.of(cart);
	}

	private static UUID userId(Jwt jwt) {
		String subject = jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(subject);
	}

}
