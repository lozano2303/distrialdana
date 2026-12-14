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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.application.MyQuotes;
import co.distrialdana.quotes.application.QuoteView;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.QuoteStatus;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

/**
 * Mis cotizaciones (07-api/contracts/07-quotes.yaml, HU-QUO-006 y HU-QUO-007). Por ahora solo el cliente, y cada quien
 * las suyas: el asesor llega con HU-QUO-003.
 */
@RestController
@RequestMapping(MyQuotesController.BASE)
@PreAuthorize("hasRole('customer')")
class MyQuotesController {

	static final String BASE = "/api/v1/quotes/quotes";

	private static final int MAX_PAGE_SIZE = 100;

	private final MyQuotes quotes;

	MyQuotesController(MyQuotes quotes) {
		this.quotes = quotes;
	}

	record CancelRequest(@Pattern(regexp = "wrong_order|not_needed|slow_response|other",
			message = "Escoge uno de los motivos.") String motive) {
	}

	record SummaryBody(UUID quoteId, String quoteNumber, String status, QuoteBody.BranchBody branch, int totalBoxes,
			BigDecimal totalAmount, Instant requestedAt) {

		static SummaryBody of(QuoteView view) {
			return new SummaryBody(view.quote().quoteId(), view.quote().number(),
					view.quote().status().name().toLowerCase(Locale.ROOT), QuoteBody.BranchBody.of(view),
					view.quote().totalBoxes(), null, view.quote().requestedAt());
		}

	}

	record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	record PageBody(List<SummaryBody> items, PageInfo page) {

		PageBody {
			items = List.copyOf(items);
		}

	}

	@GetMapping
	PageBody list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		QuoteView.Page found = quotes.list(CurrentUser.id(jwt), status(status), page, size);
		return new PageBody(found.items().stream().map(SummaryBody::of).toList(),
				new PageInfo(page, size, found.total(), (found.total() + size - 1) / size));
	}

	@GetMapping("/{quoteId}")
	QuoteBody see(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID quoteId, HttpServletResponse response) {
		return body(quotes.see(CurrentUser.id(jwt), quoteId), response);
	}

	@PostMapping("/{quoteId}/cancel")
	QuoteBody cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID quoteId,
			@Valid @RequestBody(required = false) CancelRequest request, HttpServletResponse response) {
		CancelMotive motive = request == null || request.motive() == null ? null
				: CancelMotive.valueOf(request.motive().toUpperCase(Locale.ROOT));
		return body(quotes.cancel(CurrentUser.id(jwt), quoteId, motive), response);
	}

	private static QuoteBody body(QuoteView view, HttpServletResponse response) {
		response.setHeader(HttpHeaders.ETAG, "\"" + view.quote().version() + "\"");
		return QuoteBody.of(view);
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
