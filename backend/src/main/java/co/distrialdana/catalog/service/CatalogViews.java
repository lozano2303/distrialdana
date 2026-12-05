package co.distrialdana.catalog.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;

/** Lo que devuelven las rutas del catálogo (contracts/05-catalog.yaml). */
public final class CatalogViews {

	private CatalogViews() {
	}

	public record SegmentView(long segmentId, String name, int sortOrder, boolean isActive) {
	}

	public record CategoryView(long categoryId, String name, int sortOrder, boolean isActive,
			List<SegmentView> segments) {

		public CategoryView {
			segments = List.copyOf(segments);
		}

	}

	public record LineView(int lineId, String code, String name, List<CategoryView> categories) {

		public LineView {
			categories = List.copyOf(categories);
		}

	}

	public record BrandView(long brandId, String name, boolean isActive) {
	}

	public record PartnerView(long partnerId, String name, String code, int lineId, UUID logoFileId, String logoUrl,
			boolean isActive, List<BrandView> brands) {

		public PartnerView {
			brands = List.copyOf(brands);
		}

	}

	public record ProductSummary(UUID productId, String slug, String name, String brandName, String partnerName,
			String mainImageUrl, UUID mainPresentationId, int presentationCount, List<PresentationThumbnail> presentationImages, boolean soldOut,
			boolean isActive) {

		public ProductSummary {
			presentationImages = List.copyOf(presentationImages);
		}

	}

	/** La miniatura de una presentación en la tarjeta. */
	public record PresentationThumbnail(UUID presentationId, String url) {
	}

	public record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	public record ProductPage(List<ProductSummary> items, PageInfo page) {

		public ProductPage {
			items = List.copyOf(items);
		}

	}

	/** {@code availableBoxes} solo llega con sesión; sin sesión no se incluye en el JSON. */
	public record PresentationView(UUID presentationId, String reference, String shortName, String packaging,
			int unitsPerBox, int sortOrder, boolean soldOut,
			@JsonInclude(JsonInclude.Include.NON_NULL) Integer availableBoxes, boolean isActive) {
	}

	public record ImageView(long imageId, UUID fileId, UUID presentationId, String url, int sortOrder) {
	}

	public record ProductView(UUID productId, String slug, String name, String commercialName, String description,
			BrandView brand, long segmentId, boolean isActive, List<PresentationView> presentations,
			List<ImageView> images) {

		public ProductView {
			presentations = List.copyOf(presentations);
			images = List.copyOf(images);
		}

	}

	/** El producto con su ETag, que es su versión. */
	public record Tagged(ProductView product, String tag) {
	}

	public record AvailabilityView(UUID presentationId, int availableBoxes, boolean soldOut) {
	}

	/**
	 * Un cambio para el catálogo sin internet: {@code data} es el objeto JSON tal como lo armó la consulta, null en un
	 * {@code remove}.
	 */
	public record CatalogChange(String entity, String id, String action, @JsonRawValue String data,
			Instant changedAt) {
	}

	/** Una página de cambios; {@code nextCursor} es null cuando no hay más. */
	public record CatalogChangesPage(List<CatalogChange> items, Instant serverTime, String nextCursor) {

		public CatalogChangesPage {
			items = List.copyOf(items);
		}

	}

	/** El ETag de un producto: su versión entre comillas. */
	public static String tag(int version) {
		return "\"" + version + "\"";
	}

}
