package co.distrialdana.catalog.web;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.catalog.service.CatalogService;
import co.distrialdana.catalog.service.CatalogService.ProductFilter;
import co.distrialdana.catalog.service.CatalogService.Sort;
import co.distrialdana.catalog.service.CatalogViews.AvailabilityView;
import co.distrialdana.catalog.service.CatalogViews.LineView;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;
import co.distrialdana.catalog.service.CatalogViews.ProductPage;
import co.distrialdana.catalog.service.CatalogViews.ProductView;
import co.distrialdana.catalog.service.CatalogViews.Tagged;
import co.distrialdana.platform.ApiException;

/**
 * Rutas públicas del catálogo (contracts/05-catalog.yaml, HU-CAT-001 a 003). Se ven sin sesión; con sesión, el
 * detalle trae además las cajas disponibles. La administración y el catálogo sin internet llegan después.
 */
@RestController
@RequestMapping(CatalogController.BASE)
class CatalogController {

	static final String BASE = "/api/v1/catalog";

	private static final int MAX_PAGE_SIZE = 100;

	/** La clasificación y los aliados cambian poco: se guardan en caché 5 minutos. */
	private static final CacheControl SHORT_PUBLIC_CACHE = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();

	private final CatalogService catalog;

	CatalogController(CatalogService catalog) {
		this.catalog = catalog;
	}

	@GetMapping("/lines")
	ResponseEntity<Items<LineView>> lines(@RequestParam(required = false) Long partnerId) {
		return ResponseEntity.ok().cacheControl(SHORT_PUBLIC_CACHE).body(new Items<>(catalog.lines(partnerId)));
	}

	@GetMapping("/partners")
	ResponseEntity<Items<PartnerView>> partners(@RequestParam(required = false) Integer lineId) {
		return ResponseEntity.ok().cacheControl(SHORT_PUBLIC_CACHE).body(new Items<>(catalog.partners(lineId)));
	}

	@GetMapping("/products")
	ProductPage products(@RequestParam(required = false) String q, @RequestParam(required = false) Integer lineId,
			@RequestParam(required = false) Long partnerId, @RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) Long segmentId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String sort) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		return catalog.products(new ProductFilter(q, lineId, partnerId, categoryId, segmentId), Sort.parse(sort),
				page, size);
	}

	@GetMapping("/product-pages/{slug}")
	ProductView productPage(@PathVariable String slug, @AuthenticationPrincipal Jwt jwt) {
		return catalog.productBySlug(slug, jwt != null).product();
	}

	@GetMapping("/products/{productId}")
	ResponseEntity<ProductView> product(@PathVariable UUID productId, @AuthenticationPrincipal Jwt jwt) {
		Tagged product = catalog.product(productId, jwt != null);
		return ResponseEntity.ok().eTag(product.tag()).body(product.product());
	}

	@GetMapping("/presentations/{presentationId}/availability")
	AvailabilityView availability(@PathVariable UUID presentationId) {
		return catalog.availability(presentationId);
	}

	record Items<T>(List<T> items) {

		Items {
			items = List.copyOf(items);
		}

	}

}
