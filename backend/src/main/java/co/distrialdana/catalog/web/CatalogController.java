package co.distrialdana.catalog.web;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.catalog.service.CatalogService;
import co.distrialdana.catalog.service.OfflineCatalogService;
import co.distrialdana.catalog.service.CatalogService.ProductFilter;
import co.distrialdana.catalog.service.CatalogService.Sort;
import co.distrialdana.catalog.service.CatalogViews.AvailabilityView;
import co.distrialdana.catalog.service.CatalogViews.CatalogChangesPage;
import co.distrialdana.catalog.service.CatalogViews.LineShowcase;
import co.distrialdana.catalog.service.CatalogViews.LineView;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;
import co.distrialdana.catalog.service.CatalogViews.ProductPage;
import co.distrialdana.catalog.service.CatalogViews.ProductView;
import co.distrialdana.catalog.service.CatalogViews.Tagged;
import co.distrialdana.catalog.service.StockScope;
import co.distrialdana.customers.CustomerAccounts;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Rutas de consulta del catálogo (contracts/05-catalog.yaml, HU-CAT-001 a 003). Se ven sin sesión; las cajas
 * disponibles, solo con sesión y según la agencia ({@code agencyId}). {@code includeInactive} es solo para el
 * administrador. Los cambios van en {@link CatalogAdminController}.
 */
@RestController
@RequestMapping(CatalogController.BASE)
class CatalogController {

	static final String BASE = "/api/v1/catalog";

	private static final int MAX_PAGE_SIZE = 100;

	/** La clasificación y los aliados cambian poco: se guardan en caché 5 minutos, solo lo público. */
	// El navegador vuelve a pedirlo siempre (así un logo o un aliado nuevo se ve al instante); el CDN lo guarda 5 minutos
	private static final CacheControl SHORT_PUBLIC_CACHE = CacheControl.maxAge(Duration.ZERO)
		.sMaxAge(Duration.ofMinutes(5))
		.cachePublic();

	private final CatalogService catalog;

	private final OfflineCatalogService offline;

	private final CustomerAccounts accounts;

	CatalogController(CatalogService catalog, OfflineCatalogService offline, CustomerAccounts accounts) {
		this.catalog = catalog;
		this.offline = offline;
		this.accounts = accounts;
	}

	@GetMapping("/lines")
	ResponseEntity<Items<LineView>> lines(@RequestParam(required = false) Long partnerId,
			@RequestParam(defaultValue = "false") boolean includeInactive, Authentication auth) {
		requireAdminFor(includeInactive, auth);
		return cached(includeInactive).body(new Items<>(catalog.lines(partnerId, includeInactive)));
	}

	/** Las imágenes de cada línea para el inicio (E4 de 12-ux-ui/catalog-redesign.md). */
	@GetMapping("/lines/showcase")
	ResponseEntity<Items<LineShowcase>> showcase() {
		return cached(false).body(new Items<>(catalog.showcase()));
	}

	@GetMapping("/partners")
	ResponseEntity<Items<PartnerView>> partners(@RequestParam(required = false) Integer lineId,
			@RequestParam(defaultValue = "false") boolean includeInactive, Authentication auth) {
		requireAdminFor(includeInactive, auth);
		return cached(includeInactive).body(new Items<>(catalog.partners(lineId, includeInactive)));
	}

	@GetMapping("/products")
	ProductPage products(@RequestParam(required = false) String q, @RequestParam(required = false) Integer lineId,
			@RequestParam(required = false) Long partnerId, @RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) Long segmentId, @RequestParam(required = false) Long brandId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String sort,
			@RequestParam(required = false) Integer agencyId,
			@RequestParam(defaultValue = "false") boolean includeInactive, Authentication auth) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		requireAdminFor(includeInactive, auth);
		return catalog.products(new ProductFilter(q, lineId, partnerId, categoryId, segmentId, brandId), Sort.parse(sort),
				page, size, includeInactive, stock(agencyId, auth));
	}

	@GetMapping("/product-pages/{slug}")
	ProductView productPage(@PathVariable String slug, @RequestParam(required = false) Integer agencyId,
			Authentication auth) {
		return catalog.productBySlug(slug, stock(agencyId, auth)).product();
	}

	/**
	 * El ETag es la versión del producto, para el If-Match del panel. Va directo en la respuesta y no en un
	 * {@code ResponseEntity}: así Spring no responde 304 a un If-None-Match, porque lo agotado y las cajas cambian sin
	 * cambiar la versión.
	 */
	@GetMapping("/products/{productId}")
	ProductView product(@PathVariable UUID productId, @RequestParam(required = false) Integer agencyId,
			@RequestParam(defaultValue = "false") boolean includeInactive, Authentication auth,
			HttpServletResponse response) {
		requireAdminFor(includeInactive, auth);
		Tagged product = catalog.product(productId, stock(agencyId, auth), includeInactive);
		response.setHeader(HttpHeaders.ETAG, product.tag());
		return product.product();
	}

	@GetMapping("/presentations/{presentationId}/availability")
	AvailabilityView availability(@PathVariable UUID presentationId, @RequestParam(required = false) Integer agencyId,
			Authentication auth) {
		StockScope stock = stock(agencyId, auth);
		if (!stock.withBoxes()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "agency_required", "Escoge tu sucursal",
					"Envía agencyId con la agencia que atiende tu sucursal.");
		}
		return catalog.availability(presentationId, stock);
	}

	/**
	 * El catálogo para la app de campo sin internet (HU-CAT-005, ADR-009): sin {@code since}, todo lo activo; con
	 * {@code since}, lo que cambió. Solo asesores y mercaderistas, que son quienes usan la app.
	 */
	@GetMapping("/offline/changes")
	@PreAuthorize("hasAnyRole('sales_advisor', 'merchandiser')")
	CatalogChangesPage offlineChanges(@RequestParam(required = false) Instant since,
			@RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String after) {
		if (limit < 1 || limit > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"limit va de 1 a 100.");
		}
		return offline.changes(since, limit, after);
	}

	private static ResponseEntity.BodyBuilder cached(boolean includeInactive) {
		return includeInactive ? ResponseEntity.ok().cacheControl(CacheControl.noStore())
				: ResponseEntity.ok().cacheControl(SHORT_PUBLIC_CACHE);
	}

	private static boolean signedIn(Authentication auth) {
		return auth instanceof JwtAuthenticationToken;
	}

	/**
	 * De qué agencia son lo agotado y las cajas (12-ux-ui/cart.md). Un cliente solo ve las cajas de las agencias de sus
	 * sucursales habilitadas, y sin escoger una no ve ninguna; el personal interno ve las de cualquiera y, sin escoger,
	 * la suma.
	 */
	private StockScope stock(Integer agencyId, Authentication auth) {
		if (agencyId == null) {
			return isStaff(auth) ? StockScope.ALL_AGENCIES : StockScope.PUBLIC;
		}
		if (!signedIn(auth)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"Para ver las cajas de una agencia necesitas iniciar sesión.");
		}
		if (!isStaff(auth) && !accounts.isServedBy(UUID.fromString(auth.getName()), agencyId)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "agency_not_allowed", "Esa agencia no te atiende",
					"Solo puedes ver las cajas de las agencias de tus sucursales habilitadas.");
		}
		return StockScope.of(agencyId);
	}

	/** Cualquier rol que no sea el de cliente. */
	private static boolean isStaff(Authentication auth) {
		return signedIn(auth) && auth.getAuthorities()
			.stream()
			.map(GrantedAuthority::getAuthority)
			.anyMatch(role -> role != null && role.startsWith("ROLE_") && !"ROLE_customer".equals(role));
	}

	/** Lo inactivo solo lo ve el administrador: sin sesión, 401; con otro rol, 403. */
	private static void requireAdminFor(boolean includeInactive, Authentication auth) {
		if (!includeInactive) {
			return;
		}
		if (!signedIn(auth)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"Para ver lo inactivo del catálogo necesitas iniciar sesión como administrador.");
		}
		boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_admin".equals(a.getAuthority()));
		if (!admin) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso",
					"Solo el administrador ve lo inactivo del catálogo.");
		}
	}

	record Items<T>(List<T> items) {

		Items {
			items = List.copyOf(items);
		}

	}

}
