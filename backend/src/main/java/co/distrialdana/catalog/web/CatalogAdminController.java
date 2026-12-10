package co.distrialdana.catalog.web;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.catalog.service.CatalogAdminService;
import co.distrialdana.catalog.service.CatalogAdminService.Actor;
import co.distrialdana.catalog.service.CatalogAdminService.ClassificationChanges;
import co.distrialdana.catalog.service.CatalogAdminService.PartnerChanges;
import co.distrialdana.catalog.service.CatalogAdminService.PresentationChanges;
import co.distrialdana.catalog.service.CatalogAdminService.ProductChanges;
import co.distrialdana.catalog.service.CatalogAdminService.TaggedPresentation;
import co.distrialdana.catalog.service.CatalogViews.BrandView;
import co.distrialdana.catalog.service.CatalogViews.CategoryView;
import co.distrialdana.catalog.service.CatalogViews.ImageView;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;
import co.distrialdana.catalog.service.CatalogViews.PresentationView;
import co.distrialdana.catalog.service.CatalogViews.ProductView;
import co.distrialdana.catalog.service.CatalogViews.SegmentView;
import co.distrialdana.catalog.service.CatalogViews.Tagged;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * La administración del catálogo (contracts/05-catalog.yaml, etiqueta admin): solo el rol admin. Los PATCH cambian solo
 * lo que viene; los del producto y sus presentaciones piden el If-Match del producto.
 */
@RestController
@RequestMapping(CatalogController.BASE)
@PreAuthorize("hasRole('admin')")
class CatalogAdminController {

	static final String SLUG = "^[a-z0-9]+(-[a-z0-9]+)*$";

	private final CatalogAdminService admin;

	CatalogAdminController(CatalogAdminService admin) {
		this.admin = admin;
	}

	record CategoryRequest(@NotNull Integer lineId, @NotBlank @Size(max = 80) String name, @Min(0) Integer sortOrder) {
	}

	record SegmentRequest(@NotBlank @Size(max = 80) String name, @Min(0) Integer sortOrder) {
	}

	record PartnerRequest(@NotBlank @Size(max = 120) String name, @NotNull Integer lineId,
			@Size(min = 1, max = 30) String code, UUID logoFileId, @Size(max = 200) String description) {
	}

	record BrandRequest(@NotBlank @Size(max = 120) String name) {
	}

	record ProductRequest(@NotNull Long brandId, @NotNull Long segmentId, @Size(min = 1, max = 150) String commercialName,
			@NotBlank @Size(max = 180) @Pattern(regexp = SLUG) String slug, String description) {
	}

	record PresentationRequest(@NotBlank @Size(max = 30) String reference, @NotBlank @Size(max = 150) String shortName,
			@Size(max = 120) String packaging, @NotNull @Min(1) Integer unitsPerBox, @Min(0) Integer sortOrder) {
	}

	record ImageRequest(@NotNull UUID fileId, UUID presentationId, @Min(0) Integer sortOrder) {
	}

	// ----- Clasificación -----

	@PostMapping("/categories")
	ResponseEntity<CategoryView> createCategory(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody CategoryRequest request, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(admin.createCategory(actor(jwt, http), request.lineId(), request.name(), order(request.sortOrder())));
	}

	@PatchMapping("/categories/{categoryId}")
	CategoryView updateCategory(@AuthenticationPrincipal Jwt jwt, @PathVariable long categoryId,
			@RequestBody Map<String, Object> body, HttpServletRequest http) {
		return admin.updateCategory(actor(jwt, http), categoryId, classification(PatchBody.of(body)));
	}

	@PostMapping("/categories/{categoryId}/segments")
	ResponseEntity<SegmentView> createSegment(@AuthenticationPrincipal Jwt jwt, @PathVariable long categoryId,
			@Valid @RequestBody SegmentRequest request, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(admin.createSegment(actor(jwt, http), categoryId, request.name(), order(request.sortOrder())));
	}

	@PatchMapping("/segments/{segmentId}")
	SegmentView updateSegment(@AuthenticationPrincipal Jwt jwt, @PathVariable long segmentId,
			@RequestBody Map<String, Object> body, HttpServletRequest http) {
		return admin.updateSegment(actor(jwt, http), segmentId, classification(PatchBody.of(body)));
	}

	private static ClassificationChanges classification(PatchBody patch) {
		return new ClassificationChanges(patch.text("name", 80), patch.integer("sortOrder", 0), patch.bool("isActive").orElse(null));
	}

	// ----- Aliados y marcas -----

	@PostMapping("/partners")
	ResponseEntity<PartnerView> createPartner(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody PartnerRequest request, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(admin.createPartner(actor(jwt, http), request.name(), request.lineId(), request.code(),
					request.logoFileId(), request.description()));
	}

	@PatchMapping("/partners/{partnerId}")
	PartnerView updatePartner(@AuthenticationPrincipal Jwt jwt, @PathVariable long partnerId,
			@RequestBody Map<String, Object> body, HttpServletRequest http) {
		PatchBody patch = PatchBody.of(body);
		return admin.updatePartner(actor(jwt, http), partnerId,
				new PartnerChanges(patch.text("name", 120), patch.integer("lineId", 1), patch.text("code", 30),
						patch.has("logoFileId"), patch.nullableUuid("logoFileId"), patch.has("description"),
						patch.nullableText("description", 200), patch.bool("isActive").orElse(null)));
	}

	@PostMapping("/partners/{partnerId}/brands")
	ResponseEntity<BrandView> createBrand(@AuthenticationPrincipal Jwt jwt, @PathVariable long partnerId,
			@Valid @RequestBody BrandRequest request, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(admin.createBrand(actor(jwt, http), partnerId, request.name()));
	}

	@PatchMapping("/brands/{brandId}")
	BrandView updateBrand(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
			@RequestBody Map<String, Object> body, HttpServletRequest http) {
		PatchBody patch = PatchBody.of(body);
		return admin.updateBrand(actor(jwt, http), brandId, patch.text("name", 120), patch.bool("isActive").orElse(null));
	}

	// ----- Productos -----

	@PostMapping("/products")
	ResponseEntity<ProductView> createProduct(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody ProductRequest request, HttpServletRequest http) {
		Tagged product = admin.createProduct(actor(jwt, http), request.brandId(), request.segmentId(),
				request.commercialName(), request.slug(), request.description());
		return ResponseEntity.created(URI.create(CatalogController.BASE + "/products/" + product.product().productId()))
			.eTag(product.tag())
			.body(product.product());
	}

	@PatchMapping("/products/{productId}")
	ResponseEntity<ProductView> updateProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody Map<String, Object> body, HttpServletRequest http) {
		PatchBody patch = PatchBody.of(body);
		ProductChanges changes = new ProductChanges(patch.id("brandId"), patch.id("segmentId"),
				patch.has("commercialName"), patch.nullableText("commercialName", 150),
				patch.text("slug", 180, SLUG), patch.has("description"), patch.nullableText("description", 10_000));
		Tagged product = admin.updateProduct(actor(jwt, http), productId, changes, ifMatch);
		return ResponseEntity.ok().eTag(product.tag()).body(product.product());
	}

	@PostMapping("/products/{productId}/deactivate")
	ResponseEntity<Void> deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest http) {
		return ResponseEntity.noContent()
			.eTag(admin.setProductActive(actor(jwt, http), productId, false, ifMatch))
			.build();
	}

	@PostMapping("/products/{productId}/activate")
	ResponseEntity<Void> activate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest http) {
		return ResponseEntity.noContent()
			.eTag(admin.setProductActive(actor(jwt, http), productId, true, ifMatch))
			.build();
	}

	// ----- Presentaciones -----

	@PostMapping("/products/{productId}/presentations")
	ResponseEntity<PresentationView> createPresentation(@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID productId, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody PresentationRequest request, HttpServletRequest http) {
		TaggedPresentation created = admin.createPresentation(actor(jwt, http), productId,
				new PresentationChanges(request.reference(), request.shortName(), true, request.packaging(),
						request.unitsPerBox(), request.sortOrder(), null),
				ifMatch);
		return ResponseEntity.status(HttpStatus.CREATED).eTag(created.tag()).body(created.presentation());
	}

	@PatchMapping("/presentations/{presentationId}")
	ResponseEntity<PresentationView> updatePresentation(@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID presentationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody Map<String, Object> body, HttpServletRequest http) {
		PatchBody patch = PatchBody.of(body);
		PresentationChanges changes = new PresentationChanges(patch.text("reference", 30),
				patch.text("shortName", 150), patch.has("packaging"), patch.nullableText("packaging", 120),
				patch.integer("unitsPerBox", 1), patch.integer("sortOrder", 0), patch.bool("isActive").orElse(null));
		TaggedPresentation updated = admin.updatePresentation(actor(jwt, http), presentationId, changes, ifMatch);
		return ResponseEntity.ok().eTag(updated.tag()).body(updated.presentation());
	}

	// ----- Imágenes -----

	@PostMapping("/products/{productId}/images")
	ResponseEntity<ImageView> addImage(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId,
			@Valid @RequestBody ImageRequest request, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(admin.addImage(actor(jwt, http), productId, request.fileId(), request.presentationId(),
					order(request.sortOrder())));
	}

	@DeleteMapping("/products/{productId}/images/{imageId}")
	ResponseEntity<Void> removeImage(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId,
			@PathVariable long imageId, HttpServletRequest http) {
		admin.removeImage(actor(jwt, http), productId, imageId);
		return ResponseEntity.noContent().build();
	}

	private static int order(Integer sortOrder) {
		return sortOrder == null ? 0 : sortOrder;
	}

	private static Actor actor(Jwt jwt, HttpServletRequest http) {
		String subject = jwt == null ? null : jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return new Actor(UUID.fromString(subject), http.getRemoteAddr());
	}

}
