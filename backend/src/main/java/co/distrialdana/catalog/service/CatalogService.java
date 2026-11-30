package co.distrialdana.catalog.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.catalog.service.CatalogViews.AvailabilityView;
import co.distrialdana.catalog.service.CatalogViews.BrandView;
import co.distrialdana.catalog.service.CatalogViews.CategoryView;
import co.distrialdana.catalog.service.CatalogViews.ImageView;
import co.distrialdana.catalog.service.CatalogViews.LineView;
import co.distrialdana.catalog.service.CatalogViews.PageInfo;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;
import co.distrialdana.catalog.service.CatalogViews.PresentationView;
import co.distrialdana.catalog.service.CatalogViews.ProductPage;
import co.distrialdana.catalog.service.CatalogViews.ProductSummary;
import co.distrialdana.catalog.service.CatalogViews.ProductView;
import co.distrialdana.catalog.service.CatalogViews.SegmentView;
import co.distrialdana.catalog.service.CatalogViews.Tagged;
import co.distrialdana.platform.ApiException;
import co.distrialdana.storage.StoredFiles;

/**
 * El catálogo público (HU-CAT-001 a 003): la clasificación, los aliados, recorrer y buscar productos, y su detalle con
 * lo disponible. El SQL es fijo; los filtros opcionales van como parámetros.
 * <p>
 * Un producto sale solo si él, su marca, su aliado, su segmento, su categoría y su línea están activos y le queda al
 * menos una presentación activa ({@link #VISIBLE}). Disponible = cajas en stock − reservas vigentes (ADR-012): una
 * reserva en el carrito ya vencida no cuenta, aunque el worker todavía no la haya borrado.
 */
@Service
public class CatalogService {

	static final int MAX_QUERY_LENGTH = 80;

	/** Cómo se puede ordenar la lista de productos; sin orden, con búsqueda va primero lo que coincide en el nombre. */
	public enum Sort {

		RELEVANCE, NAME_ASC, NAME_DESC;

		/** {@code name,asc} o {@code name,desc}; cualquier otra cosa es un 400. */
		public static Sort parse(String value) {
			if (value == null || value.isBlank()) {
				return RELEVANCE;
			}
			return switch (value.strip()) {
				case "name", "name,asc" -> NAME_ASC;
				case "name,desc" -> NAME_DESC;
				default -> throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_sort", "El orden no es válido",
						"sort acepta name,asc o name,desc.");
			};
		}

	}

	/** Las cajas disponibles de la presentación {@code pr}, nunca menos de cero. Pide el parámetro {@code :now}. */
	private static final String AVAILABLE = """
			greatest(coalesce((select st.boxes_in_stock from catalog.presentation_stock st
			                   where st.presentation_id = pr.presentation_id), 0)
			         - coalesce((select sum(r.boxes) from catalog.stock_reservation r
			                     where r.presentation_id = pr.presentation_id
			                       and (r.status = 'in_review' or r.expires_at > :now)), 0), 0)
			""";

	/** Los productos que se pueden ver, con su nombre ya resuelto y el texto en que se busca. */
	private static final String VISIBLE = """
			with visible as (
			  select p.product_id, p.slug, p.description, p.version, p.segment_id,
			         coalesce(p.commercial_name,
			                  (select pr.short_name from catalog.presentation pr
			                   where pr.product_id = p.product_id and pr.is_active
			                   order by pr.sort_order, pr.reference limit 1)) as name,
			         b.brand_id, b.name as brand_name, pa.partner_id, pa.name as partner_name,
			         c.category_id, c.product_line_id,
			         catalog.search_key(concat_ws(' ', p.commercial_name, b.name, pa.name, c.name, s.name,
			           (select string_agg(pr.short_name || ' ' || pr.reference, ' ') from catalog.presentation pr
			            where pr.product_id = p.product_id and pr.is_active))) as search_text
			  from catalog.product p
			  join catalog.brand b on b.brand_id = p.brand_id and b.is_active
			  join catalog.partner pa on pa.partner_id = b.partner_id and pa.is_active
			  join catalog.segment s on s.segment_id = p.segment_id and s.is_active
			  join catalog.category c on c.category_id = s.category_id and c.is_active
			  join catalog.product_line l on l.product_line_id = c.product_line_id and l.is_active
			  where p.is_active
			    and exists (select 1 from catalog.presentation pr where pr.product_id = p.product_id and pr.is_active)
			)
			""";

	/**
	 * Cada palabra de lo que se buscó tiene que estar en algún campo del producto (CA1 y CA2). {@code :q} llega con los
	 * comodines de LIKE escapados: lo que escribe la persona se busca tal cual.
	 */
	private static final String PRODUCT_FILTER = """
			where (cast(:lineId as integer) is null or v.product_line_id = :lineId)
			  and (cast(:partnerId as bigint) is null or v.partner_id = :partnerId)
			  and (cast(:categoryId as bigint) is null or v.category_id = :categoryId)
			  and (cast(:segmentId as bigint) is null or v.segment_id = :segmentId)
			  and (cast(:q as text) is null or not exists (
			        select 1 from regexp_split_to_table(catalog.search_key(:q), '\\s+') as w(word)
			        where w.word <> '' and v.search_text not like '%' || w.word || '%'))
			""";

	/** Si ninguna presentación activa tiene cajas, el producto está agotado. */
	private static final String SOLD_OUT = """
			not exists (select 1 from catalog.presentation pr
			            where pr.product_id = v.product_id and pr.is_active and {available} > 0)
			""".replace("{available}", AVAILABLE);

	/** La imagen principal: la del producto en general antes que la de una presentación, y la de menor orden. */
	private static final String MAIN_IMAGE = """
			(select i.stored_file_id from catalog.product_image i
			 where i.product_id = v.product_id and i.removed_at is null
			 order by (i.presentation_id is not null), i.sort_order, i.product_image_id limit 1)
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final StoredFiles files;

	private final Clock clock;

	CatalogService(NamedParameterJdbcTemplate jdbc, StoredFiles files, Clock clock) {
		this.jdbc = jdbc;
		this.files = files;
		this.clock = clock;
	}

	/**
	 * Las líneas activas con sus categorías y segmentos (CA1). Con {@code partnerId}, solo la línea de ese aliado y las
	 * categorías y segmentos donde tiene productos que se ven (CA2).
	 */
	@Transactional(readOnly = true)
	public List<LineView> lines(Long partnerId) {
		Map<Integer, LineRow> lines = new LinkedHashMap<>();
		jdbc.query(VISIBLE + """
				select l.product_line_id, l.code, l.name as line_name,
				       c.category_id, c.name as category_name, s.segment_id, s.name as segment_name
				from catalog.product_line l
				left join catalog.category c on c.product_line_id = l.product_line_id and c.is_active
				left join catalog.segment s on s.category_id = c.category_id and s.is_active
				where l.is_active
				  and (cast(:partnerId as bigint) is null
				       or exists (select 1 from visible v
				                  where v.partner_id = :partnerId and v.segment_id = s.segment_id
				                    and v.product_line_id = l.product_line_id))
				order by l.sort_order, l.name, c.sort_order, c.name, s.sort_order, s.name
				""", new MapSqlParameterSource("partnerId", partnerId), (ResultSet rs) -> {
			LineRow line = lines.computeIfAbsent(rs.getInt("product_line_id"),
					id -> new LineRow(id, string(rs, "code"), string(rs, "line_name")));
			long categoryId = rs.getLong("category_id");
			if (rs.wasNull()) {
				return;
			}
			CategoryRow category = line.categories.computeIfAbsent(categoryId,
					id -> new CategoryRow(id, string(rs, "category_name")));
			long segmentId = rs.getLong("segment_id");
			if (!rs.wasNull()) {
				category.segments.add(new SegmentView(segmentId, rs.getString("segment_name")));
			}
		});
		return lines.values().stream().map(LineRow::view).toList();
	}

	/** Los aliados activos, de una línea o de todas, con sus marcas activas. */
	@Transactional(readOnly = true)
	public List<PartnerView> partners(Integer lineId) {
		Map<Long, PartnerRow> partners = new LinkedHashMap<>();
		jdbc.query("""
				select pa.partner_id, pa.name, pa.product_line_id, pa.logo_file_id, b.brand_id, b.name as brand_name
				from catalog.partner pa
				join catalog.product_line l on l.product_line_id = pa.product_line_id and l.is_active
				left join catalog.brand b on b.partner_id = pa.partner_id and b.is_active
				where pa.is_active and (cast(:lineId as integer) is null or pa.product_line_id = :lineId)
				order by l.sort_order, pa.sort_order, pa.name, b.name
				""", new MapSqlParameterSource("lineId", lineId), (ResultSet rs) -> {
			PartnerRow partner = partners.computeIfAbsent(rs.getLong("partner_id"),
					id -> new PartnerRow(id, string(rs, "name"), integer(rs, "product_line_id"),
							uuid(rs, "logo_file_id")));
			long brandId = rs.getLong("brand_id");
			if (!rs.wasNull()) {
				partner.brands.add(new BrandView(brandId, rs.getString("brand_name")));
			}
		});
		Map<UUID, String> logos = files.publicUrls(
				partners.values().stream().map(p -> p.logoFileId).filter(Objects::nonNull).toList());
		return partners.values()
			.stream()
			.map(p -> new PartnerView(p.id, p.name, p.lineId, p.logoFileId == null ? null : logos.get(p.logoFileId),
					p.brands))
			.toList();
	}

	/** Recorrer por línea, aliado, categoría o segmento, y buscar sin tildes ni mayúsculas (HU-CAT-001 y 003). */
	@Transactional(readOnly = true)
	public ProductPage products(ProductFilter filter, Sort sort, int page, int size) {
		String query = filter.q() == null || filter.q().isBlank() ? null : filter.q().strip();
		if (query != null && query.length() > MAX_QUERY_LENGTH) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "La búsqueda es muy larga",
					"Escribe máximo " + MAX_QUERY_LENGTH + " caracteres.");
		}
		MapSqlParameterSource params = new MapSqlParameterSource("lineId", filter.lineId())
			.addValue("partnerId", filter.partnerId())
			.addValue("categoryId", filter.categoryId())
			.addValue("segmentId", filter.segmentId())
			.addValue("q", query == null ? null : escapeLike(query))
			.addValue("now", now())
			.addValue("limit", size)
			.addValue("offset", (long) page * size);
		Long total = jdbc.queryForObject(VISIBLE + "select count(*) from visible v " + PRODUCT_FILTER, params,
				Long.class);
		String order = switch (sort) {
			case NAME_ASC -> "v.name, v.slug";
			case NAME_DESC -> "v.name desc, v.slug desc";
			case RELEVANCE -> """
					(cast(:q as text) is not null
					 and catalog.search_key(v.name) like '%' || catalog.search_key(:q) || '%') desc, v.name, v.slug
					""";
		};
		List<SummaryRow> rows = jdbc.query(VISIBLE + """
				select v.product_id, v.slug, v.name, v.brand_name, v.partner_name,
				       {mainImage} as main_file_id, {soldOut} as sold_out
				from visible v
				""".replace("{mainImage}", MAIN_IMAGE).replace("{soldOut}", SOLD_OUT) + PRODUCT_FILTER + "order by " + order
				+ " limit :limit offset :offset", params,
				(rs, row) -> new SummaryRow(rs.getObject("product_id", UUID.class), rs.getString("slug"),
						rs.getString("name"), rs.getString("brand_name"), rs.getString("partner_name"),
						uuid(rs, "main_file_id"), rs.getBoolean("sold_out")));
		Map<UUID, String> images = files
			.publicUrls(rows.stream().map(SummaryRow::mainFileId).filter(Objects::nonNull).toList());
		long count = total == null ? 0 : total;
		return new ProductPage(rows.stream()
			.map(r -> new ProductSummary(r.productId, r.slug, r.name, r.brandName, r.partnerName,
					r.mainFileId == null ? null : images.get(r.mainFileId), r.soldOut))
			.toList(), new PageInfo(page, size, count, (count + size - 1) / size));
	}

	/** El detalle por su URL pública (HU-CAT-002). Las cajas disponibles solo con sesión. */
	@Transactional(readOnly = true)
	public Tagged productBySlug(String slug, boolean withBoxes) {
		return product("v.slug = :key", slug, withBoxes);
	}

	@Transactional(readOnly = true)
	public Tagged product(UUID productId, boolean withBoxes) {
		return product("v.product_id = :key", productId, withBoxes);
	}

	/** Las cajas disponibles de una presentación que se ve en el catálogo. */
	@Transactional(readOnly = true)
	public AvailabilityView availability(UUID presentationId) {
		MapSqlParameterSource params = new MapSqlParameterSource("presentationId", presentationId).addValue("now",
				now());
		return jdbc.query(VISIBLE + """
				select pr.presentation_id, {available} as available
				from catalog.presentation pr
				join visible v on v.product_id = pr.product_id
				where pr.presentation_id = :presentationId and pr.is_active
				""".replace("{available}", AVAILABLE), params, (rs, row) -> {
			int available = rs.getInt("available");
			return new AvailabilityView(presentationId, available, available == 0);
		}).stream().findFirst().orElseThrow(CatalogService::notFound);
	}

	private Tagged product(String condition, Object key, boolean withBoxes) {
		MapSqlParameterSource params = new MapSqlParameterSource("key", key).addValue("now", now());
		Optional<DetailRow> found = jdbc.query(VISIBLE + """
				select v.product_id, v.slug, v.name, v.description, v.brand_id, v.brand_name, v.segment_id, v.version
				from visible v where
				""" + condition, params,
				(rs, row) -> new DetailRow(rs.getObject("product_id", UUID.class), rs.getString("slug"),
						rs.getString("name"), rs.getString("description"),
						new BrandView(rs.getLong("brand_id"), rs.getString("brand_name")), rs.getLong("segment_id"),
						rs.getInt("version")))
			.stream()
			.findFirst();
		DetailRow product = found.orElseThrow(CatalogService::notFound);
		params.addValue("productId", product.productId);
		List<PresentationView> presentations = jdbc.query("""
				select pr.presentation_id, pr.reference, pr.short_name, pr.packaging, pr.units_per_box, {available} as available
				from catalog.presentation pr
				where pr.product_id = :productId and pr.is_active
				order by pr.sort_order, pr.reference
				""".replace("{available}", AVAILABLE), params, (rs, row) -> {
			int available = rs.getInt("available");
			return new PresentationView(rs.getObject("presentation_id", UUID.class), rs.getString("reference"),
					rs.getString("short_name"), rs.getString("packaging"), rs.getInt("units_per_box"), available == 0,
					withBoxes ? available : null);
		});
		List<ImageRow> imageRows = jdbc.query("""
				select i.product_image_id, i.stored_file_id, i.presentation_id, i.sort_order
				from catalog.product_image i
				where i.product_id = :productId and i.removed_at is null
				order by i.sort_order, i.product_image_id
				""", params, (rs, row) -> new ImageRow(rs.getLong("product_image_id"),
				rs.getObject("stored_file_id", UUID.class), uuid(rs, "presentation_id"), rs.getInt("sort_order")));
		Map<UUID, String> urls = files.publicUrls(imageRows.stream().map(ImageRow::fileId).toList());
		List<ImageView> images = imageRows.stream()
			.filter(i -> urls.containsKey(i.fileId))
			.map(i -> new ImageView(i.imageId, i.fileId, i.presentationId, urls.get(i.fileId), i.sortOrder))
			.toList();
		return new Tagged(new ProductView(product.productId, product.slug, product.name, product.description,
				product.brand, product.segmentId, presentations, images), "\"" + product.version + "\"");
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No encontramos el producto",
				"No existe o ya no está en el catálogo.");
	}

	/** Lo que escribe la persona se busca tal cual: % y _ no son comodines. */
	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static String string(ResultSet rs, String column) {
		try {
			return rs.getString(column);
		}
		catch (SQLException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static int integer(ResultSet rs, String column) {
		try {
			return rs.getInt(column);
		}
		catch (SQLException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static UUID uuid(ResultSet rs, String column) {
		try {
			return rs.getObject(column, UUID.class);
		}
		catch (SQLException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Los filtros de la lista de productos; todos son opcionales. */
	public record ProductFilter(String q, Integer lineId, Long partnerId, Long categoryId, Long segmentId) {
	}

	private record SummaryRow(UUID productId, String slug, String name, String brandName, String partnerName,
			UUID mainFileId, boolean soldOut) {
	}

	private record DetailRow(UUID productId, String slug, String name, String description, BrandView brand,
			long segmentId, int version) {
	}

	private record ImageRow(long imageId, UUID fileId, UUID presentationId, int sortOrder) {
	}

	private static final class LineRow {

		private final int id;

		private final String code;

		private final String name;

		private final Map<Long, CategoryRow> categories = new LinkedHashMap<>();

		LineRow(int id, String code, String name) {
			this.id = id;
			this.code = code;
			this.name = name;
		}

		LineView view() {
			return new LineView(id, code, name, categories.values().stream().map(CategoryRow::view).toList());
		}

	}

	private static final class CategoryRow {

		private final long id;

		private final String name;

		private final List<SegmentView> segments = new ArrayList<>();

		CategoryRow(long id, String name) {
			this.id = id;
			this.name = name;
		}

		CategoryView view() {
			return new CategoryView(id, name, segments);
		}

	}

	private static final class PartnerRow {

		private final long id;

		private final String name;

		private final int lineId;

		private final UUID logoFileId;

		private final List<BrandView> brands = new ArrayList<>();

		PartnerRow(long id, String name, int lineId, UUID logoFileId) {
			this.id = id;
			this.name = name;
			this.lineId = lineId;
			this.logoFileId = logoFileId;
		}

	}

}
