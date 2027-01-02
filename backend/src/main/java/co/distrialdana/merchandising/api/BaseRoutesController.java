package co.distrialdana.merchandising.api;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import co.distrialdana.merchandising.api.RouteBody.CustomerBody;
import co.distrialdana.merchandising.application.BaseRoutes;
import co.distrialdana.merchandising.application.BaseRoutes.Option;
import co.distrialdana.merchandising.application.BaseRoutes.OptionPage;
import co.distrialdana.merchandising.application.BaseRoutes.RouteView;
import co.distrialdana.merchandising.application.BaseRoutes.Summary;
import co.distrialdana.merchandising.application.Merchandisers.Merchandiser;
import co.distrialdana.merchandising.domain.BaseRoute;
import co.distrialdana.merchandising.domain.RouteRuleBroken;
import co.distrialdana.platform.ApiException;
import jakarta.validation.Valid;

/** Armar la ruta base de cualquier agencia (contracts/08-merchandising.yaml, HU-MER-001): coordinador y administrador. */
@RestController
@RequestMapping("/api/v1/merchandising")
@PreAuthorize("hasAnyRole('marketing_coordinator', 'admin')")
class BaseRoutesController {

	private static final int MAX_PAGE_SIZE = 100;

	private static final int MAX_QUERY_LENGTH = 100;

	private final BaseRoutes routes;

	BaseRoutesController(BaseRoutes routes) {
		this.routes = routes;
	}

	record Items<T>(List<T> items) {

		Items {
			items = List.copyOf(items);
		}

	}

	record VisitsByWeek(int week1, int week2) {
	}

	record SummaryBody(UUID userId, String name, Integer agencyId, boolean hasRoute, VisitsByWeek visitsByWeek,
			int inactiveCustomers) {

		static SummaryBody of(Summary summary) {
			BaseRoute route = summary.route();
			return new SummaryBody(summary.merchandiser().userId(), summary.merchandiser().name(),
					summary.merchandiser().agencyId(), !route.items().isEmpty(),
					new VisitsByWeek(route.visitsIn(1), route.visitsIn(2)), summary.inactiveCustomers());
		}

	}

	record OwnerBody(UUID userId, String name) {

		static OwnerBody of(Merchandiser merchandiser) {
			return new OwnerBody(merchandiser.userId(), merchandiser.name());
		}

	}

	record OptionBody(@JsonUnwrapped CustomerBody customer, List<OwnerBody> inRoutesOf) {

		OptionBody {
			inRoutesOf = List.copyOf(inRoutesOf);
		}

		static OptionBody of(Option option) {
			return new OptionBody(CustomerBody.of(option.customer()),
					option.inRoutesOf().stream().map(OwnerBody::of).toList());
		}

	}

	record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	record OptionsBody(List<OptionBody> items, PageInfo page) {

		OptionsBody {
			items = List.copyOf(items);
		}

	}

	@GetMapping("/merchandisers")
	Items<SummaryBody> merchandisers(@RequestParam(required = false) Integer agencyId) {
		return new Items<>(routes.list(agencyId).stream().map(SummaryBody::of).toList());
	}

	@GetMapping("/merchandisers/{userId}/base-route")
	ResponseEntity<RouteBody> get(@PathVariable UUID userId) {
		return answer(routes.get(userId));
	}

	@PutMapping("/merchandisers/{userId}/base-route")
	ResponseEntity<RouteBody> save(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody SaveRouteRequest request) {
		return answer(routes.save(userId, toRoute(request), ifMatch, CurrentUser.id(jwt)));
	}

	@GetMapping("/customers")
	OptionsBody customers(@RequestParam(required = false) String q,
			@RequestParam(required = false) Integer municipalityId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		if (q != null && q.length() > MAX_QUERY_LENGTH) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_query", "La búsqueda es muy larga",
					"q tiene hasta 100 caracteres.");
		}
		OptionPage found = routes.searchCustomers(q, municipalityId, page, size);
		return new OptionsBody(found.items().stream().map(OptionBody::of).toList(),
				new PageInfo(page, size, found.total(), (found.total() + size - 1) / size));
	}

	private static ResponseEntity<RouteBody> answer(RouteView view) {
		return ResponseEntity.ok().eTag(view.tag()).body(RouteBody.of(view));
	}

	private static BaseRoute toRoute(SaveRouteRequest request) {
		try {
			return request.toRoute();
		}
		catch (RouteRuleBroken ex) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_route", "La ruta no es válida",
					switch (ex.rule()) {
						case POSITIONS -> "Los bloques de cada día van en orden desde 1, sin repetir ni saltar puestos.";
						case TWO_LUNCHES -> "Cada día lleva un solo almuerzo.";
						case DAY_TOO_LONG -> "Un día tiene hasta 12 horas de bloques.";
					});
		}
	}

}
