package co.distrialdana.catalog.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.catalog.CartStock;
import co.distrialdana.catalog.service.CatalogViews.AvailabilityView;
import co.distrialdana.catalog.service.CatalogViews.BrandView;
import co.distrialdana.catalog.service.CatalogViews.CategoryView;
import co.distrialdana.catalog.service.CatalogViews.ImageView;
import co.distrialdana.catalog.service.CatalogViews.LineShowcase;
import co.distrialdana.catalog.service.CatalogViews.LineView;
import co.distrialdana.catalog.service.CatalogViews.PageInfo;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;
import co.distrialdana.catalog.service.CatalogViews.PresentationThumbnail;
import co.distrialdana.catalog.service.CatalogViews.PresentationView;
import co.distrialdana.catalog.service.CatalogViews.ProductPage;
import co.distrialdana.catalog.service.CatalogViews.ProductSummary;
import co.distrialdana.catalog.service.CatalogViews.ProductView;
import co.distrialdana.catalog.service.CatalogViews.SegmentView;
import co.distrialdana.catalog.service.CatalogViews.ShowcaseItem;
import co.distrialdana.catalog.service.CatalogViews.Tagged;
import co.distrialdana.platform.ApiException;
import co.distrialdana.storage.StoredFiles;

/**
 * Las consultas del catálogo (HU-CAT-001 a 003): la clasificación, los aliados, recorrer y buscar productos, y su
 * detalle con lo disponible. El SQL es fijo; los filtros opcionales van como parámetros.
 * <p>
 * Para el público, un producto sale solo si él, su marca, su aliado, su segmento, su categoría y su línea están activos
 * y le queda al menos una presentación activa. Con {@code includeInactive} (solo el administrador, lo revisa el
 * controlador) sale todo. Disponible = cajas en stock − reservas vigentes de cada agencia (ADR-012): una reserva en el
 * carrito ya vencida no cuenta, aunque el worker todavía no la haya borrado. {@link StockScope} dice de cuál agencia.
 */
@Service
public class CatalogService {

	static final int MAX_QUERY_LENGTH = 80;

	/** Cuántas imágenes lleva cada línea en el inicio. */
	static final int SHOWCASE_PER_LINE = 8;

	/** El día cambia a medianoche de Colombia. */
	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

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

	/**
	 * Las cajas disponibles de la presentación {@code pr} en la agencia {@code :agencyId} o, si es null, en todas. Cada
	 * agencia cuenta por aparte y nunca menos de cero: lo reservado de más en una no le resta a otra. Pide {@code :now}.
	 */
	private static final String AVAILABLE = """
			coalesce((select sum(greatest(st.boxes_in_stock
			                              - coalesce((select sum(r.boxes) from catalog.stock_reservation r
			                                          where r.presentation_id = st.presentation_id
			                                            and r.agency_id = st.agency_id
			                                            and (r.status = 'in_review' or r.expires_at > :now)), 0), 0))
			          from catalog.presentation_stock st
			          where st.presentation_id = pr.presentation_id
			            and (cast(:agencyId as integer) is null or st.agency_id = :agencyId)), 0)
			""";

	/**
	 * Los productos con su nombre ya resuelto y el texto en que se busca, que la base guarda y mantiene con triggers
	 * ({@code product.search_text}). {@code {visible}} se cambia por las condiciones de lo que ve el público, o por nada
	 * si se incluye lo inactivo.
	 */
	private static final String PRODUCTS = """
			with visible as (
			  select p.product_id, p.slug, p.commercial_name, p.description, p.version, p.segment_id, p.is_active,
			         coalesce(p.commercial_name,
			                  (select pr.short_name from catalog.presentation pr
			                   where pr.product_id = p.product_id
			                   order by pr.is_active desc, pr.sort_order, pr.reference limit 1),
			                  p.slug) as name,
			         b.brand_id, b.name as brand_name, b.is_active as brand_active,
			         pa.partner_id, pa.name as partner_name, c.category_id, c.product_line_id,
			         c.name as category_name, s.name as segment_name, p.search_text
			  from catalog.product p
			  join catalog.brand b on b.brand_id = p.brand_id
			  join catalog.partner pa on pa.partner_id = b.partner_id
			  join catalog.segment s on s.segment_id = p.segment_id
			  join catalog.category c on c.category_id = s.category_id
			  join catalog.product_line l on l.product_line_id = c.product_line_id
			  {visible}
			)
			""";

	private static final String ONLY_VISIBLE = """
			where p.is_active and b.is_active and pa.is_active and s.is_active and c.is_active and l.is_active
			  and exists (select 1 from catalog.presentation pr where pr.product_id = p.product_id and pr.is_active)
			""";

	/** Los filtros de la lista; las palabras de la búsqueda se suman con {@link #wordFilter(int, boolean)}. */
	private static final String PRODUCT_FILTER = """
			where (cast(:lineId as integer) is null or v.product_line_id = :lineId)
			  and (cast(:partnerId as bigint) is null or v.partner_id = :partnerId)
			  and (cast(:categoryId as bigint) is null or v.category_id = :categoryId)
			  and (cast(:segmentId as bigint) is null or v.segment_id = :segmentId)
			  and (cast(:brandId as bigint) is null or v.brand_id = :brandId)
			""";

	/**
	 * Cada palabra de lo que se buscó tiene que estar en el texto de búsqueda del producto (CA1 y CA2). Las palabras
	 * ({@code :w0}, {@code :w1}…) llegan con los comodines de LIKE escapados: lo que escribe la persona se busca tal cual.
	 * Con {@code forgiving}, una palabra de 4 o más letras y números también vale si se parece (trigramas, {@code <%}),
	 * para perdonar un error de escritura: "suavitell" encuentra Suavitel. Con otros signos (un % o un _) solo vale tal
	 * cual. El SQL solo cambia con el número de palabras, que no pasa de 40 por el largo máximo de la búsqueda.
	 */
	private static String wordFilter(int words, boolean forgiving) {
		StringBuilder sql = new StringBuilder();
		for (int i = 0; i < words; i++) {
			String word = "catalog.search_key(:w" + i + ")";
			sql.append("  and (v.search_text like '%' || ").append(word).append(" || '%'");
			if (forgiving) {
				sql.append(" or (length(:w").append(i).append(") >= 4 and :w").append(i).append(" ~ '^[[:alnum:]]+$' and ")
					.append(word)
					.append(" OPERATOR(public.<%) v.search_text)");
			}
			sql.append(")\n");
		}
		return sql.toString();
	}

	/** Si alguna palabra puede perdonar un error: 4 o más letras y números, como en {@link #wordFilter}. */
	private static boolean anyForgivable(List<String> words) {
		return words.stream().anyMatch(word -> word.length() >= 4 && word.matches("[\\p{L}\\p{N}]+"));
	}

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

	/** La presentación de la imagen principal, si es de una. */
	private static final String MAIN_PRESENTATION = MAIN_IMAGE.replace("select i.stored_file_id", "select i.presentation_id");

	/** Las presentaciones activas, las mismas que muestra el detalle. */
	private static final String PRESENTATIONS = """
			(select count(*) from catalog.presentation pr where pr.product_id = v.product_id and pr.is_active)
			""";

	/**
	 * Las miniaturas de la tarjeta: las primeras presentaciones activas con imagen propia, en el orden del detalle, cada
	 * una con su imagen de menor orden. Trae 4 porque luego se quita la de la imagen principal y quedan 3. Solo para
	 * productos con más de una presentación.
	 */
	private static final String THUMBNAILS = """
			select t.product_id, t.presentation_id, t.stored_file_id
			from (
			  select pr.product_id, pr.presentation_id, img.stored_file_id,
			         row_number() over (partition by pr.product_id order by pr.sort_order, pr.reference) as position
			  from catalog.presentation pr
			  join lateral (
			    select i.stored_file_id from catalog.product_image i
			    where i.presentation_id = pr.presentation_id and i.removed_at is null
			    order by i.sort_order, i.product_image_id limit 1
			  ) img on true
			  where pr.product_id in (:ids) and pr.is_active
			) t
			where t.position <= 4
			order by t.product_id, t.position
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final StoredFiles files;

	private final Clock clock;

	private final PublicCatalogCache cache;

	CatalogService(NamedParameterJdbcTemplate jdbc, StoredFiles files, Clock clock, PublicCatalogCache cache) {
		this.jdbc = jdbc;
		this.files = files;
		this.clock = clock;
		this.cache = cache;
	}

	private static String products(boolean includeInactive) {
		return PRODUCTS.replace("{visible}", includeInactive ? "" : ONLY_VISIBLE);
	}

	/**
	 * Las líneas con sus categorías y segmentos (CA1). Con {@code partnerId}, solo la línea de ese aliado y las
	 * categorías y segmentos donde tiene productos que se ven (CA2). Con {@code includeInactive}, también las categorías
	 * y los segmentos inactivos. Lo del público sale de la caché.
	 */
	@Transactional(readOnly = true)
	public List<LineView> lines(Long partnerId, boolean includeInactive) {
		return includeInactive ? loadLines(partnerId, true) : cache.lines(partnerId, () -> loadLines(partnerId, false));
	}

	private List<LineView> loadLines(Long partnerId, boolean includeInactive) {
		Map<Integer, LineRow> lines = new LinkedHashMap<>();
		String active = includeInactive ? "" : " and {table}.is_active";
		jdbc.query(products(false) + """
				select l.product_line_id, l.code, l.name as line_name,
				       c.category_id, c.name as category_name, c.sort_order as category_order,
				       c.is_active as category_active,
				       s.segment_id, s.name as segment_name, s.sort_order as segment_order, s.is_active as segment_active,
				       case when cast(:partnerId as bigint) is not null then
				         (select count(*) from visible v where v.partner_id = :partnerId and v.segment_id = s.segment_id)
				       end as segment_products
				from catalog.product_line l
				left join catalog.category c on c.product_line_id = l.product_line_id{category}
				left join catalog.segment s on s.category_id = c.category_id{segment}
				where l.is_active
				  and (cast(:partnerId as bigint) is null
				       or exists (select 1 from visible v
				                  where v.partner_id = :partnerId and v.segment_id = s.segment_id
				                    and v.product_line_id = l.product_line_id))
				order by l.sort_order, l.name, c.sort_order, c.name, s.sort_order, s.name
				""".replace("{category}", active.replace("{table}", "c")).replace("{segment}", active.replace("{table}", "s")),
				new MapSqlParameterSource("partnerId", partnerId), (ResultSet rs) -> {
					LineRow line = lines.computeIfAbsent(rs.getInt("product_line_id"),
							id -> new LineRow(id, string(rs, "code"), string(rs, "line_name")));
					long categoryId = rs.getLong("category_id");
					if (rs.wasNull()) {
						return;
					}
					CategoryRow category = line.categories.computeIfAbsent(categoryId,
							id -> new CategoryRow(id, string(rs, "category_name"), integer(rs, "category_order"),
									bool(rs, "category_active")));
					long segmentId = rs.getLong("segment_id");
					if (!rs.wasNull()) {
						category.segments.add(new SegmentView(segmentId, rs.getString("segment_name"),
								rs.getInt("segment_order"), rs.getBoolean("segment_active")));
						Long products = rs.getObject("segment_products", Long.class);
						if (products != null) {
							category.products = (category.products == null ? 0 : category.products) + products.intValue();
						}
					}
				});
		return lines.values().stream().map(LineRow::view).toList();
	}

	/** Una categoría con todos sus segmentos, para la administración. */
	@Transactional(readOnly = true)
	public Optional<CategoryView> category(long categoryId) {
		List<SegmentView> segments = jdbc.query("""
				select segment_id, name, sort_order, is_active from catalog.segment
				where category_id = :categoryId order by sort_order, name
				""", new MapSqlParameterSource("categoryId", categoryId), (rs, row) -> segment(rs));
		return jdbc.query("""
				select category_id, name, sort_order, is_active from catalog.category where category_id = :categoryId
				""", new MapSqlParameterSource("categoryId", categoryId),
				(rs, row) -> new CategoryView(rs.getLong("category_id"), rs.getString("name"), rs.getInt("sort_order"),
						rs.getBoolean("is_active"), segments))
			.stream()
			.findFirst();
	}

	@Transactional(readOnly = true)
	public Optional<SegmentView> segment(long segmentId) {
		return jdbc.query("select segment_id, name, sort_order, is_active from catalog.segment where segment_id = :id",
				new MapSqlParameterSource("id", segmentId), (rs, row) -> segment(rs)).stream().findFirst();
	}

	private static SegmentView segment(ResultSet rs) throws SQLException {
		return new SegmentView(rs.getLong("segment_id"), rs.getString("name"), rs.getInt("sort_order"),
				rs.getBoolean("is_active"));
	}

	/**
	 * Los aliados, de una línea o de todas, con sus marcas. Para el público, solo los activos y sus marcas activas; con
	 * {@code includeInactive}, todos. Lo del público sale de la caché.
	 */
	@Transactional(readOnly = true)
	public List<PartnerView> partners(Integer lineId, boolean includeInactive) {
		return includeInactive ? partners(lineId, null, true) : cache.partners(lineId, () -> partners(lineId, null, false));
	}

	@Transactional(readOnly = true)
	public Optional<PartnerView> partner(long partnerId) {
		return partners(null, partnerId, true).stream().findFirst();
	}

	private List<PartnerView> partners(Integer lineId, Long partnerId, boolean includeInactive) {
		Map<Long, PartnerRow> partners = new LinkedHashMap<>();
		jdbc.query("""
				select pa.partner_id, pa.name, pa.code, pa.product_line_id, pa.logo_file_id, pa.description, pa.is_active,
				       b.brand_id, b.name as brand_name, b.is_active as brand_active
				from catalog.partner pa
				join catalog.product_line l on l.product_line_id = pa.product_line_id
				left join catalog.brand b on b.partner_id = pa.partner_id
				  and (cast(:includeInactive as boolean) or b.is_active)
				where (cast(:includeInactive as boolean) or (pa.is_active and l.is_active))
				  and (cast(:lineId as integer) is null or pa.product_line_id = :lineId)
				  and (cast(:partnerId as bigint) is null or pa.partner_id = :partnerId)
				order by l.sort_order, pa.sort_order, pa.name, b.name
				""", new MapSqlParameterSource("lineId", lineId).addValue("partnerId", partnerId)
			.addValue("includeInactive", includeInactive), (ResultSet rs) -> {
				PartnerRow partner = partners.computeIfAbsent(rs.getLong("partner_id"),
						id -> new PartnerRow(id, string(rs, "name"), string(rs, "code"),
								integer(rs, "product_line_id"), uuid(rs, "logo_file_id"), string(rs, "description"),
								bool(rs, "is_active")));
				long brandId = rs.getLong("brand_id");
				if (!rs.wasNull()) {
					partner.brands.add(new BrandView(brandId, rs.getString("brand_name"), rs.getBoolean("brand_active")));
				}
			});
		Map<UUID, String> logos = files.publicUrls(
				partners.values().stream().map(p -> p.logoFileId).filter(Objects::nonNull).toList());
		return partners.values()
			.stream()
			.map(p -> new PartnerView(p.id, p.name, p.code, p.lineId, p.logoFileId,
					p.logoFileId == null ? null : logos.get(p.logoFileId), p.description, p.active, p.brands))
			.toList();
	}

	@Transactional(readOnly = true)
	public Optional<BrandView> brand(long brandId) {
		return jdbc.query("select brand_id, name, is_active from catalog.brand where brand_id = :id",
				new MapSqlParameterSource("id", brandId),
				(rs, row) -> new BrandView(rs.getLong("brand_id"), rs.getString("name"), rs.getBoolean("is_active")))
			.stream()
			.findFirst();
	}

	/**
	 * Las imágenes de cada línea activa (E4 de 12-ux-ui/catalog-redesign.md): hasta 8 productos visibles con imagen,
	 * turnándose entre aliados (el primero de cada uno, luego el segundo…). Dentro de un aliado el orden sale del día,
	 * así cambia a diario sin guardar nada. Para el público, de la caché.
	 */
	@Transactional(readOnly = true)
	public List<LineShowcase> showcase() {
		String day = LocalDate.now(clock.withZone(COLOMBIA)).toString();
		return cache.showcase(day, () -> loadShowcase(day));
	}

	private List<LineShowcase> loadShowcase(String day) {
		record Row(int lineId, String code, String slug, String name, String partnerName, UUID fileId) {
		}
		List<Row> rows = jdbc.query(products(false) + """
				, with_image as (
				  select v.product_id, v.slug, v.name, v.partner_id, v.partner_name, v.product_line_id,
				         {mainImage} as file_id
				  from visible v
				), turns as (
				  select w.*, row_number() over (partition by w.partner_id
				                                 order by md5(w.product_id::text || :day)) as turn
				  from with_image w
				  where w.file_id is not null
				), ordered as (
				  select t.*, row_number() over (partition by t.product_line_id
				                                 order by t.turn, pa.sort_order, pa.name) as position
				  from turns t
				  join catalog.partner pa on pa.partner_id = t.partner_id
				)
				select l.product_line_id, l.code, o.slug, o.name, o.partner_name, o.file_id
				from catalog.product_line l
				left join ordered o on o.product_line_id = l.product_line_id and o.position <= :perLine
				where l.is_active
				order by l.sort_order, l.product_line_id, o.position
				""".replace("{mainImage}", MAIN_IMAGE),
				new MapSqlParameterSource("day", day).addValue("perLine", SHOWCASE_PER_LINE),
				(rs, row) -> new Row(rs.getInt("product_line_id"), rs.getString("code"), rs.getString("slug"),
						rs.getString("name"), rs.getString("partner_name"), rs.getObject("file_id", UUID.class)));
		Map<UUID, String> images = files
			.publicUrls(rows.stream().map(Row::fileId).filter(Objects::nonNull).distinct().toList());
		Map<Integer, LineShowcase> lines = new LinkedHashMap<>();
		Map<Integer, List<ShowcaseItem>> items = new LinkedHashMap<>();
		for (Row row : rows) {
			List<ShowcaseItem> list = items.computeIfAbsent(row.lineId(), id -> new ArrayList<>());
			lines.putIfAbsent(row.lineId(), new LineShowcase(row.lineId(), row.code(), List.of()));
			String url = row.fileId() == null ? null : images.get(row.fileId());
			if (url != null) {
				list.add(new ShowcaseItem(row.slug(), row.name(), row.partnerName(), url));
			}
		}
		return lines.values()
			.stream()
			.map(line -> new LineShowcase(line.lineId(), line.code(), items.get(line.lineId())))
			.toList();
	}

	/** Recorrer por línea, aliado, categoría o segmento, y buscar sin tildes ni mayúsculas (HU-CAT-001 y 003). */
	@Transactional(readOnly = true)
	public ProductPage products(ProductFilter filter, Sort sort, int page, int size, boolean includeInactive,
			StockScope stock) {
		String query = filter.q() == null || filter.q().isBlank() ? null : filter.q().strip();
		if (query != null && query.length() > MAX_QUERY_LENGTH) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "La búsqueda es muy larga",
					"Escribe máximo " + MAX_QUERY_LENGTH + " caracteres.");
		}
		String escaped = query == null ? null : escapeLike(query);
		List<String> words = escaped == null ? List.of() : List.of(escaped.split("\\s+"));
		MapSqlParameterSource params = new MapSqlParameterSource("lineId", filter.lineId())
			.addValue("partnerId", filter.partnerId())
			.addValue("categoryId", filter.categoryId())
			.addValue("segmentId", filter.segmentId())
			.addValue("brandId", filter.brandId())
			.addValue("q", escaped)
			.addValue("now", now())
			.addValue("agencyId", stock.agencyId())
			.addValue("limit", size)
			.addValue("offset", (long) page * size);
		for (int i = 0; i < words.size(); i++) {
			params.addValue("w" + i, words.get(i));
		}
		String base = products(includeInactive);
		// Primero lo exacto. Perdonar un error compara cada producto por trigramas y es caro bajo carga (tercera
		// medición, 11-quality/performance-testing.md): solo se intenta si lo exacto no encuentra nada
		String exact = PRODUCT_FILTER + wordFilter(words.size(), false);
		Page found = productPage(base, exact, sort, params, page);
		if (found.total() == 0 && anyForgivable(words)) {
			found = productPage(base, PRODUCT_FILTER + wordFilter(words.size(), true), sort, params, page);
		}
		List<SummaryRow> rows = found.rows();
		long count = found.total();
		List<UUID> several = rows.stream().filter(r -> r.presentations > 1).map(SummaryRow::productId).toList();
		List<ThumbnailRow> thumbnails = several.isEmpty() ? List.of()
				: jdbc.query(THUMBNAILS, Map.of("ids", several),
						(rs, row) -> new ThumbnailRow(rs.getObject("product_id", UUID.class),
								rs.getObject("presentation_id", UUID.class), rs.getObject("stored_file_id", UUID.class)));
		Map<UUID, String> images = files.publicUrls(Stream
			.concat(rows.stream().map(SummaryRow::mainFileId).filter(Objects::nonNull),
					thumbnails.stream().map(ThumbnailRow::fileId))
			.distinct()
			.toList());
		return new ProductPage(rows.stream()
			.map(r -> new ProductSummary(r.productId, r.slug, r.name, r.brandName, r.partnerName, r.categoryName,
					r.segmentName, r.mainFileId == null ? null : images.get(r.mainFileId), r.mainPresentationId,
					r.mainUnitsPerBox, r.presentations,
					thumbnails.stream()
						.filter(t -> t.productId.equals(r.productId) && !t.presentationId.equals(r.mainPresentationId)
								&& images.containsKey(t.fileId))
						.limit(3)
						.map(t -> new PresentationThumbnail(t.presentationId, images.get(t.fileId)))
						.toList(),
					r.soldOut, r.active))
			.toList(), new PageInfo(page, size, count, (count + size - 1) / size));
	}

	/** El detalle por su URL pública (HU-CAT-002). */
	@Transactional(readOnly = true)
	public Tagged productBySlug(String slug, StockScope stock) {
		return product("v.slug = :key", slug, stock, false);
	}

	/** El detalle por su id. Con {@code includeInactive}, también el producto inactivo y sus presentaciones inactivas. */
	@Transactional(readOnly = true)
	public Tagged product(UUID productId, StockScope stock, boolean includeInactive) {
		return product("v.product_id = :key", productId, stock, includeInactive);
	}

	/** Una presentación cualquiera, activa o no, con sus cajas en todas las agencias: para la administración. */
	@Transactional(readOnly = true)
	public Optional<PresentationView> presentation(UUID presentationId) {
		return jdbc.query(PRESENTATION_COLUMNS + "where pr.presentation_id = :presentationId",
				new MapSqlParameterSource("presentationId", presentationId).addValue("now", now())
					.addValue("agencyId", null),
				(rs, row) -> presentation(rs, true))
			.stream()
			.findFirst();
	}

	/** Las cajas disponibles de una presentación que se ve en el catálogo. */
	@Transactional(readOnly = true)
	public AvailabilityView availability(UUID presentationId, StockScope stock) {
		MapSqlParameterSource params = new MapSqlParameterSource("presentationId", presentationId).addValue("now", now())
			.addValue("agencyId", stock.agencyId());
		return jdbc.query(products(false) + """
				select pr.presentation_id, {available} as available
				from catalog.presentation pr
				join visible v on v.product_id = pr.product_id
				where pr.presentation_id = :presentationId and pr.is_active
				""".replace("{available}", AVAILABLE), params, (rs, row) -> {
			int available = rs.getInt("available");
			return new AvailabilityView(presentationId, available, available == 0);
		}).stream().findFirst().orElseThrow(CatalogService::notFound);
	}

	private static final String PRESENTATION_COLUMNS = """
			select pr.presentation_id, pr.reference, pr.short_name, pr.packaging, pr.units_per_box, pr.sort_order,
			       pr.is_active, {available} as available
			from catalog.presentation pr
			""".replace("{available}", AVAILABLE);

	private static PresentationView presentation(ResultSet rs, boolean withBoxes) throws SQLException {
		int available = rs.getInt("available");
		return new PresentationView(rs.getObject("presentation_id", UUID.class), rs.getString("reference"),
				rs.getString("short_name"), rs.getString("packaging"), rs.getInt("units_per_box"),
				rs.getInt("sort_order"), available == 0, withBoxes ? available : null, rs.getBoolean("is_active"));
	}

	private Tagged product(String condition, Object key, StockScope stock, boolean includeInactive) {
		MapSqlParameterSource params = new MapSqlParameterSource("key", key).addValue("now", now())
			.addValue("agencyId", stock.agencyId());
		Optional<DetailRow> found = jdbc.query(products(includeInactive) + """
				select v.product_id, v.slug, v.name, v.commercial_name, v.description, v.brand_id, v.brand_name,
				       v.brand_active, v.segment_id, v.version, v.is_active
				from visible v where
				""" + condition, params,
				(rs, row) -> new DetailRow(rs.getObject("product_id", UUID.class), rs.getString("slug"),
						rs.getString("name"), rs.getString("commercial_name"), rs.getString("description"),
						new BrandView(rs.getLong("brand_id"), rs.getString("brand_name"),
								rs.getBoolean("brand_active")),
						rs.getLong("segment_id"), rs.getInt("version"), rs.getBoolean("is_active")))
			.stream()
			.findFirst();
		DetailRow product = found.orElseThrow(CatalogService::notFound);
		params.addValue("productId", product.productId).addValue("includeInactive", includeInactive);
		List<PresentationView> presentations = jdbc.query(PRESENTATION_COLUMNS + """
				where pr.product_id = :productId and (cast(:includeInactive as boolean) or pr.is_active)
				order by pr.sort_order, pr.reference
				""", params, (rs, row) -> presentation(rs, stock.withBoxes()));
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
		return new Tagged(new ProductView(product.productId, product.slug, product.name, product.commercialName,
				product.description, product.brand, product.segmentId, product.active, presentations, images),
				CatalogViews.tag(product.version));
	}

	/** Las cajas disponibles de esas presentaciones en una agencia. Las que no se ven en el catálogo no salen. */
	@Transactional(readOnly = true)
	public Map<UUID, Integer> availableBoxes(int agencyId, Set<UUID> presentationIds) {
		Map<UUID, Integer> boxes = new HashMap<>();
		if (presentationIds.isEmpty()) {
			return boxes;
		}
		jdbc.query(products(false) + """
				select pr.presentation_id, {available} as available
				from catalog.presentation pr
				join visible v on v.product_id = pr.product_id
				where pr.presentation_id in (:ids) and pr.is_active
				""".replace("{available}", AVAILABLE), new MapSqlParameterSource("ids", presentationIds)
			.addValue("agencyId", agencyId)
			.addValue("now", now()), row -> {
				boxes.put(row.getObject("presentation_id", UUID.class), row.getInt("available"));
			});
		return boxes;
	}

	/** De esas presentaciones, las que ve el público: activas, de un producto visible. */
	@Transactional(readOnly = true)
	public Set<UUID> visiblePresentations(Set<UUID> presentationIds) {
		if (presentationIds.isEmpty()) {
			return Set.of();
		}
		return Set.copyOf(jdbc.queryForList(products(false) + """
				select pr.presentation_id from catalog.presentation pr
				join visible v on v.product_id = pr.product_id
				where pr.presentation_id in (:ids) and pr.is_active
				""", new MapSqlParameterSource("ids", presentationIds), UUID.class));
	}

	/**
	 * Esas presentaciones como las muestra un carrito, aunque hayan salido del catálogo: con lo que tiene apartado y las
	 * cajas que podría tener en la agencia, contando las suyas. Sin agencia, ninguna.
	 */
	@Transactional(readOnly = true)
	public List<CartStock.Line> cartLines(UUID cartId, Integer agencyId, Set<UUID> presentationIds) {
		if (presentationIds.isEmpty()) {
			return List.of();
		}
		record Row(UUID presentationId, String reference, String slug, String name, String shortName, int unitsPerBox,
				UUID fileId, Integer reserved, Timestamp expiresAt, int available) {
		}
		Set<UUID> visible = visiblePresentations(presentationIds);
		List<Row> rows = jdbc.query(products(true) + """
				select pr.presentation_id, pr.reference, v.slug, v.name, pr.short_name, pr.units_per_box,
				       coalesce((select i.stored_file_id from catalog.product_image i
				                 where i.presentation_id = pr.presentation_id and i.removed_at is null
				                 order by i.sort_order, i.product_image_id limit 1), {mainImage}) as file_id,
				       own.boxes as reserved, own.expires_at,
				       greatest(coalesce(st.boxes_in_stock, 0)
				                - coalesce((select sum(r.boxes) from catalog.stock_reservation r
				                            where r.presentation_id = pr.presentation_id and r.agency_id = :agencyId
				                              and r.cart_id is distinct from :cartId
				                              and (r.status = 'in_review' or r.expires_at > :now)), 0), 0) as available
				from catalog.presentation pr
				join visible v on v.product_id = pr.product_id
				left join catalog.presentation_stock st
				  on st.presentation_id = pr.presentation_id and st.agency_id = :agencyId
				left join catalog.stock_reservation own
				  on own.cart_id = :cartId and own.presentation_id = pr.presentation_id and own.expires_at > :now
				where pr.presentation_id in (:ids)
				""".replace("{mainImage}", MAIN_IMAGE), new MapSqlParameterSource("ids", presentationIds)
			.addValue("cartId", cartId)
			.addValue("agencyId", agencyId, Types.INTEGER)
			.addValue("now", now()),
				(rs, row) -> new Row(rs.getObject("presentation_id", UUID.class), rs.getString("reference"),
						rs.getString("slug"), rs.getString("name"), rs.getString("short_name"),
						rs.getInt("units_per_box"), uuid(rs, "file_id"), rs.getObject("reserved", Integer.class),
						rs.getTimestamp("expires_at"), rs.getInt("available")));
		Map<UUID, String> images = files
			.publicUrls(rows.stream().map(Row::fileId).filter(Objects::nonNull).distinct().toList());
		return rows.stream()
			.map(r -> new CartStock.Line(r.presentationId(), r.reference(), r.slug(), r.name(), r.shortName(),
					r.unitsPerBox(), r.fileId() == null ? null : images.get(r.fileId()),
					visible.contains(r.presentationId()), r.reserved() == null ? 0 : r.reserved(),
					r.expiresAt() == null ? null : r.expiresAt().toInstant(), r.available()))
			.toList();
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	static ApiException notFound() {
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

	private static boolean bool(ResultSet rs, String column) {
		try {
			return rs.getBoolean(column);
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

	private record Page(List<SummaryRow> rows, long total) {
	}

	/** Una página de la lista con su total, para un filtro ya armado. */
	private Page productPage(String base, String where, Sort sort, MapSqlParameterSource params, int page) {
		String order = switch (sort) {
			case NAME_ASC -> "v.name, v.slug";
			case NAME_DESC -> "v.name desc, v.slug desc";
			case RELEVANCE -> """
					(cast(:q as text) is not null
					 and catalog.search_key(v.name) like '%' || catalog.search_key(:q) || '%') desc, v.name, v.slug
					""";
		};
		// Una sola pasada: la página trae el total; la imagen y lo agotado solo se calculan para la página
		List<SummaryRow> rows = jdbc.query(base + """
				, page as (
				  select v.product_id, v.slug, v.name, v.brand_name, v.partner_name, v.category_name, v.segment_name,
				         v.is_active, count(*) over () as total, row_number() over (order by {order}) as position
				  from visible v
				  {where}
				  order by position limit :limit offset :offset
				), card as (
				  select v.product_id, v.slug, v.name, v.brand_name, v.partner_name, v.category_name, v.segment_name,
				         v.is_active, v.total, v.position,
				         {mainImage} as main_file_id, {mainPresentation} as main_presentation_id,
				         {presentations} as presentations, {soldOut} as sold_out
				  from page v
				)
				-- La caja de la tarjeta: la de la presentación de la imagen principal o, si no es de una, la primera activa
				select c.*,
				       (select pr.units_per_box from catalog.presentation pr
				        where pr.product_id = c.product_id and pr.is_active
				        order by (pr.presentation_id = c.main_presentation_id) is true desc, pr.sort_order, pr.reference
				        limit 1) as main_units_per_box
				from card c order by c.position
				""".replace("{order}", order)
			.replace("{where}", where)
			.replace("{mainImage}", MAIN_IMAGE)
			.replace("{mainPresentation}", MAIN_PRESENTATION)
			.replace("{presentations}", PRESENTATIONS)
			.replace("{soldOut}", SOLD_OUT), params,
				(rs, row) -> new SummaryRow(rs.getObject("product_id", UUID.class), rs.getString("slug"),
						rs.getString("name"), rs.getString("brand_name"), rs.getString("partner_name"),
						rs.getString("category_name"), rs.getString("segment_name"), uuid(rs, "main_file_id"),
						uuid(rs, "main_presentation_id"), rs.getObject("main_units_per_box", Integer.class), rs.getInt("presentations"),
						rs.getBoolean("sold_out"),
						rs.getBoolean("is_active"),
						rs.getLong("total")));
		long count;
		if (!rows.isEmpty()) {
			count = rows.getFirst().total();
		}
		else if (page == 0) {
			count = 0;
		}
		else {
			// Pidieron una página después de la última: el total se cuenta aparte
			Long total = jdbc.queryForObject(base + "select count(*) from visible v " + where, params, Long.class);
			count = total == null ? 0 : total;
		}
		return new Page(rows, count);
	}

	/** Los filtros de la lista de productos; todos son opcionales. */
	public record ProductFilter(String q, Integer lineId, Long partnerId, Long categoryId, Long segmentId,
			Long brandId) {
	}

	private record SummaryRow(UUID productId, String slug, String name, String brandName, String partnerName,
			String categoryName, String segmentName, UUID mainFileId, UUID mainPresentationId, Integer mainUnitsPerBox,
			int presentations, boolean soldOut, boolean active, long total) {
	}

	private record ThumbnailRow(UUID productId, UUID presentationId, UUID fileId) {
	}

	private record DetailRow(UUID productId, String slug, String name, String commercialName, String description,
			BrandView brand, long segmentId, int version, boolean active) {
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

		private final int sortOrder;

		private final boolean active;

		private final List<SegmentView> segments = new ArrayList<>();

		private Integer products;

		CategoryRow(long id, String name, int sortOrder, boolean active) {
			this.id = id;
			this.name = name;
			this.sortOrder = sortOrder;
			this.active = active;
		}

		CategoryView view() {
			return new CategoryView(id, name, sortOrder, active, segments, products);
		}

	}

	private static final class PartnerRow {

		private final long id;

		private final String name;

		private final String code;

		private final int lineId;

		private final UUID logoFileId;

		private final String description;

		private final boolean active;

		private final List<BrandView> brands = new ArrayList<>();

		PartnerRow(long id, String name, String code, int lineId, UUID logoFileId, String description,
				boolean active) {
			this.id = id;
			this.name = name;
			this.code = code;
			this.lineId = lineId;
			this.logoFileId = logoFileId;
			this.description = description;
			this.active = active;
		}

	}

}
