package co.distrialdana.catalog.service;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.catalog.ProductDeactivated;
import co.distrialdana.catalog.service.CatalogViews.BrandView;
import co.distrialdana.catalog.service.CatalogViews.CategoryView;
import co.distrialdana.catalog.service.CatalogViews.ImageView;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;
import co.distrialdana.catalog.service.CatalogViews.PresentationView;
import co.distrialdana.catalog.service.CatalogViews.SegmentView;
import co.distrialdana.catalog.service.CatalogViews.Tagged;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AuditTrail;
import co.distrialdana.storage.StoredFiles;
import tools.jackson.databind.json.JsonMapper;

/**
 * La administración del catálogo (/panel/catalogo): clasificación, aliados, marcas, productos, presentaciones e
 * imágenes. Reglas (02-domain/entities-and-rules.md, contracts/05-catalog.yaml):
 * <ul>
 * <li>Nada se borra: se desactiva. Cada cambio queda en audit_log con el antes y el después, en la misma
 * transacción.</li>
 * <li>El producto es la raíz de sus presentaciones: cambiar el producto o una presentación pide el If-Match del producto
 * (428 si falta, 412 si no es el actual) y le sube la versión.</li>
 * <li>El stock no se edita aquí: lo trae el ERP. Una presentación nueva queda agotada hasta entonces.</li>
 * <li>Desactivar un producto publica {@link ProductDeactivated}.</li>
 * </ul>
 */
@Service
public class CatalogAdminService {

	private static final String MODULE = "catalog";

	private static final String IMAGE_CATEGORY = "catalog_image";

	private final NamedParameterJdbcTemplate jdbc;

	private final CatalogService catalog;

	private final StoredFiles files;

	private final AuditTrail audit;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	private final Clock clock;

	private final PublicCatalogCache cache;

	CatalogAdminService(NamedParameterJdbcTemplate jdbc, CatalogService catalog, StoredFiles files, AuditTrail audit,
			ApplicationEventPublisher events, JsonMapper json, Clock clock, PublicCatalogCache cache) {
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.files = files;
		this.audit = audit;
		this.events = events;
		this.json = json;
		this.clock = clock;
		this.cache = cache;
	}

	/** Quién hace el cambio y desde dónde (la IP en texto), para la auditoría. */
	public record Actor(UUID userId, String ipAddress) {

		InetAddress ip() {
			return InetAddress.ofLiteral(ipAddress);
		}

	}

	// ----- Clasificación -----

	/** Lo que se puede cambiar de una categoría o un segmento. null deja el valor como está. */
	public record ClassificationChanges(String name, Integer sortOrder, Boolean isActive) {
	}

	@Transactional
	public CategoryView createCategory(Actor actor, int lineId, String name, int sortOrder) {
		String clean = name.strip();
		if (count("select count(*) from catalog.product_line where product_line_id = :id", Map.of("id", lineId)) == 0) {
			throw unprocessable("unknown_line", "La línea no existe", "Elige confitería, comida o aseo.");
		}
		requireFreeName("category", "product_line_id", lineId, clean, null);
		long id = insert("""
				insert into catalog.category (product_line_id, name, sort_order) values (:lineId, :name, :sortOrder)
				returning category_id
				""", new MapSqlParameterSource("lineId", lineId).addValue("name", clean).addValue("sortOrder", sortOrder),
				Long.class);
		CategoryView created = catalog.category(id).orElseThrow();
		record(actor, "category.create", "category", Long.toString(id), null, classification(created.name(),
				created.sortOrder(), created.isActive(), Map.of("lineId", lineId)));
		return created;
	}

	@Transactional
	public CategoryView updateCategory(Actor actor, long categoryId, ClassificationChanges changes) {
		Map<String, Object> row = lockRow("category", categoryId).orElseThrow(() -> notFound("la categoría"));
		int lineId = ((Number) row.get("product_line_id")).intValue();
		Map<String, Object> before = classification(row);
		String name = changes.name() == null ? (String) row.get("name") : changes.name().strip();
		if (!name.equalsIgnoreCase((String) row.get("name"))) {
			requireFreeName("category", "product_line_id", lineId, name, categoryId);
		}
		updateClassification("category", categoryId, name, changes, row);
		CategoryView updated = catalog.category(categoryId).orElseThrow();
		record(actor, "category.update", "category", Long.toString(categoryId), before,
				classification(updated.name(), updated.sortOrder(), updated.isActive(), Map.of()));
		return updated;
	}

	@Transactional
	public SegmentView createSegment(Actor actor, long categoryId, String name, int sortOrder) {
		String clean = name.strip();
		lockRow("category", categoryId).orElseThrow(() -> notFound("la categoría"));
		requireFreeName("segment", "category_id", categoryId, clean, null);
		long id = insert("""
				insert into catalog.segment (category_id, name, sort_order) values (:categoryId, :name, :sortOrder)
				returning segment_id
				""", new MapSqlParameterSource("categoryId", categoryId).addValue("name", clean)
			.addValue("sortOrder", sortOrder), Long.class);
		SegmentView created = catalog.segment(id).orElseThrow();
		record(actor, "segment.create", "segment", Long.toString(id), null, classification(created.name(),
				created.sortOrder(), created.isActive(), Map.of("categoryId", categoryId)));
		return created;
	}

	@Transactional
	public SegmentView updateSegment(Actor actor, long segmentId, ClassificationChanges changes) {
		Map<String, Object> row = lockRow("segment", segmentId).orElseThrow(() -> notFound("el segmento"));
		long categoryId = ((Number) row.get("category_id")).longValue();
		Map<String, Object> before = classification(row);
		String name = changes.name() == null ? (String) row.get("name") : changes.name().strip();
		if (!name.equalsIgnoreCase((String) row.get("name"))) {
			requireFreeName("segment", "category_id", categoryId, name, segmentId);
		}
		updateClassification("segment", segmentId, name, changes, row);
		SegmentView updated = catalog.segment(segmentId).orElseThrow();
		record(actor, "segment.update", "segment", Long.toString(segmentId), before,
				classification(updated.name(), updated.sortOrder(), updated.isActive(), Map.of()));
		return updated;
	}

	private void updateClassification(String table, long id, String name, ClassificationChanges changes,
			Map<String, Object> row) {
		int sortOrder = changes.sortOrder() == null ? ((Number) row.get("sort_order")).intValue() : changes.sortOrder();
		boolean active = changes.isActive() == null ? (Boolean) row.get("is_active") : changes.isActive();
		jdbc.update("update catalog." + table + " set name = :name, sort_order = :sortOrder, is_active = :active,"
				+ " updated_at = :now where " + table + "_id = :id",
				new MapSqlParameterSource("id", id).addValue("name", name)
					.addValue("sortOrder", sortOrder)
					.addValue("active", active)
					.addValue("now", now()));
	}

	private static Map<String, Object> classification(Map<String, Object> row) {
		return classification((String) row.get("name"), ((Number) row.get("sort_order")).intValue(),
				(Boolean) row.get("is_active"), Map.of());
	}

	private static Map<String, Object> classification(String name, int sortOrder, boolean active,
			Map<String, Object> extra) {
		Map<String, Object> values = new LinkedHashMap<>(extra);
		values.put("name", name);
		values.put("sortOrder", sortOrder);
		values.put("isActive", active);
		return values;
	}

	// ----- Aliados y marcas -----

	/**
	 * Lo que se puede cambiar de un aliado. null deja el valor como está; {@code setLogo} con {@code logoFileId} null
	 * quita el logo.
	 */
	public record PartnerChanges(String name, Integer lineId, String code, boolean setLogo, UUID logoFileId,
			boolean setDescription, String description, Boolean isActive) {
	}

	@Transactional
	public PartnerView createPartner(Actor actor, String name, int lineId, String code, UUID logoFileId,
			String description) {
		String clean = name.strip();
		String cleanCode = code == null ? null : code.strip();
		requireLine(lineId);
		requirePartnerFree(clean, cleanCode, null);
		if (logoFileId != null) {
			files.attach(logoFileId, IMAGE_CATEGORY);
		}
		long id = insert("""
				insert into catalog.partner (product_line_id, code, name, logo_file_id, description)
				values (:lineId, :code, :name, :logo, :description) returning partner_id
				""", new MapSqlParameterSource("lineId", lineId).addValue("code", cleanCode)
			.addValue("name", clean)
			.addValue("description", blankToNull(description))
			.addValue("logo", logoFileId), Long.class);
		PartnerView created = catalog.partner(id).orElseThrow();
		record(actor, "partner.create", "partner", Long.toString(id), null, partner(created));
		return created;
	}

	@Transactional
	public PartnerView updatePartner(Actor actor, long partnerId, PartnerChanges changes) {
		lockRow("partner", partnerId).orElseThrow(() -> notFound("el aliado"));
		PartnerView current = catalog.partner(partnerId).orElseThrow();
		String name = changes.name() == null ? current.name() : changes.name().strip();
		String code = changes.code() == null ? current.code() : changes.code().strip();
		int lineId = changes.lineId() == null ? current.lineId() : changes.lineId();
		boolean active = changes.isActive() == null ? current.isActive() : changes.isActive();
		UUID logo = changes.setLogo() ? changes.logoFileId() : current.logoFileId();
		String description = changes.setDescription() ? blankToNull(changes.description()) : current.description();
		if (changes.lineId() != null) {
			requireLine(lineId);
		}
		requirePartnerFree(name.equalsIgnoreCase(current.name()) ? null : name,
				Objects.equals(code, current.code()) ? null : code, partnerId);
		if (!Objects.equals(logo, current.logoFileId())) {
			if (logo != null) {
				files.attach(logo, IMAGE_CATEGORY);
			}
			if (current.logoFileId() != null) {
				files.remove(current.logoFileId(), actor.userId(), actor.ip());
			}
		}
		jdbc.update("""
				update catalog.partner set name = :name, code = :code, product_line_id = :lineId, logo_file_id = :logo,
				       description = :description, is_active = :active, updated_at = :now
				where partner_id = :id
				""", new MapSqlParameterSource("id", partnerId).addValue("name", name)
			.addValue("code", code)
			.addValue("lineId", lineId)
			.addValue("logo", logo)
			.addValue("description", description)
			.addValue("active", active)
			.addValue("now", now()));
		PartnerView updated = catalog.partner(partnerId).orElseThrow();
		record(actor, "partner.update", "partner", Long.toString(partnerId), partner(current), partner(updated));
		return updated;
	}

	private static Map<String, Object> partner(PartnerView partner) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("name", partner.name());
		values.put("code", partner.code());
		values.put("lineId", partner.lineId());
		values.put("logoFileId", partner.logoFileId());
		values.put("description", partner.description());
		values.put("isActive", partner.isActive());
		return values;
	}

	@Transactional
	public BrandView createBrand(Actor actor, long partnerId, String name) {
		String clean = name.strip();
		lockRow("partner", partnerId).orElseThrow(() -> notFound("el aliado"));
		requireFreeName("brand", "partner_id", partnerId, clean, null);
		long id = insert("""
				insert into catalog.brand (partner_id, name) values (:partnerId, :name) returning brand_id
				""", new MapSqlParameterSource("partnerId", partnerId).addValue("name", clean), Long.class);
		BrandView created = catalog.brand(id).orElseThrow();
		record(actor, "brand.create", "brand", Long.toString(id), null,
				Map.of("partnerId", partnerId, "name", created.name(), "isActive", created.isActive()));
		return created;
	}

	@Transactional
	public BrandView updateBrand(Actor actor, long brandId, String name, Boolean isActive) {
		Map<String, Object> row = lockRow("brand", brandId).orElseThrow(() -> notFound("la marca"));
		BrandView current = catalog.brand(brandId).orElseThrow();
		String newName = name == null ? current.name() : name.strip();
		boolean active = isActive == null ? current.isActive() : isActive;
		if (!newName.equalsIgnoreCase(current.name())) {
			requireFreeName("brand", "partner_id", ((Number) row.get("partner_id")).longValue(), newName, brandId);
		}
		jdbc.update("update catalog.brand set name = :name, is_active = :active, updated_at = :now where brand_id = :id",
				new MapSqlParameterSource("id", brandId).addValue("name", newName)
					.addValue("active", active)
					.addValue("now", now()));
		BrandView updated = catalog.brand(brandId).orElseThrow();
		record(actor, "brand.update", "brand", Long.toString(brandId),
				Map.of("name", current.name(), "isActive", current.isActive()),
				Map.of("name", updated.name(), "isActive", updated.isActive()));
		return updated;
	}

	// ----- Productos -----

	/**
	 * Lo que se puede cambiar de un producto. null deja el valor como está; {@code setCommercialName} y
	 * {@code setDescription} con el valor null lo quitan.
	 */
	public record ProductChanges(Long brandId, Long segmentId, boolean setCommercialName, String commercialName,
			String slug, boolean setDescription, String description) {
	}

	@Transactional
	public Tagged createProduct(Actor actor, long brandId, long segmentId, String commercialName, String slug,
			String description) {
		requireExists("brand", brandId, "unknown_brand", "La marca no existe");
		requireExists("segment", segmentId, "unknown_segment", "El segmento no existe");
		requireFreeSlug(slug, null);
		UUID id = insert("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug, description, created_by,
				                             updated_by)
				values (:brandId, :segmentId, :name, :slug, :description, :userId, :userId)
				returning product_id
				""", new MapSqlParameterSource("brandId", brandId).addValue("segmentId", segmentId)
			.addValue("name", blankToNull(commercialName))
			.addValue("slug", slug)
			.addValue("description", blankToNull(description))
			.addValue("userId", actor.userId()), UUID.class);
		Tagged created = catalog.product(id, StockScope.ALL_AGENCIES, true);
		record(actor, "product.create", "product", id.toString(), null, product(lockProduct(id)));
		return created;
	}

	@Transactional
	public Tagged updateProduct(Actor actor, UUID productId, ProductChanges changes, String ifMatch) {
		ProductRow current = lockProduct(productId);
		requireMatch(current, ifMatch);
		long brandId = changes.brandId() == null ? current.brandId() : changes.brandId();
		long segmentId = changes.segmentId() == null ? current.segmentId() : changes.segmentId();
		String slug = changes.slug() == null ? current.slug() : changes.slug();
		String name = changes.setCommercialName() ? blankToNull(changes.commercialName()) : current.commercialName();
		String description = changes.setDescription() ? blankToNull(changes.description()) : current.description();
		if (changes.brandId() != null) {
			requireExists("brand", brandId, "unknown_brand", "La marca no existe");
		}
		if (changes.segmentId() != null) {
			requireExists("segment", segmentId, "unknown_segment", "El segmento no existe");
		}
		if (!slug.equals(current.slug())) {
			requireFreeSlug(slug, productId);
		}
		jdbc.update("""
				update catalog.product set brand_id = :brandId, segment_id = :segmentId, commercial_name = :name,
				       slug = :slug, description = :description
				where product_id = :id
				""", new MapSqlParameterSource("id", productId).addValue("brandId", brandId)
			.addValue("segmentId", segmentId)
			.addValue("name", name)
			.addValue("slug", slug)
			.addValue("description", description));
		bump(productId, actor);
		record(actor, "product.update", "product", productId.toString(), product(current),
				product(lockProduct(productId)));
		return catalog.product(productId, StockScope.ALL_AGENCIES, true);
	}

	/** Activa o desactiva el producto y devuelve su ETag nuevo. Si ya estaba así, no cambia nada. */
	@Transactional
	public String setProductActive(Actor actor, UUID productId, boolean active, String ifMatch) {
		ProductRow current = lockProduct(productId);
		requireMatch(current, ifMatch);
		if (current.active() == active) {
			return CatalogViews.tag(current.version());
		}
		jdbc.update("update catalog.product set is_active = :active where product_id = :id",
				new MapSqlParameterSource("id", productId).addValue("active", active));
		bump(productId, actor);
		record(actor, active ? "product.activate" : "product.deactivate", "product", productId.toString(),
				Map.of("isActive", current.active()), Map.of("isActive", active));
		if (!active) {
			events.publishEvent(new ProductDeactivated(productId, actor.userId()));
		}
		return CatalogViews.tag(current.version() + 1);
	}

	private static Map<String, Object> product(ProductRow product) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("brandId", product.brandId());
		values.put("segmentId", product.segmentId());
		values.put("commercialName", product.commercialName());
		values.put("slug", product.slug());
		values.put("description", product.description());
		values.put("isActive", product.active());
		return values;
	}

	// ----- Presentaciones -----

	/** Una presentación nueva o los cambios de una; en los cambios, null deja el valor como está. */
	public record PresentationChanges(String reference, String shortName, boolean setPackaging, String packaging,
			Integer unitsPerBox, Integer sortOrder, Boolean isActive) {
	}

	/** La presentación como quedó y el ETag nuevo de su producto. */
	public record TaggedPresentation(PresentationView presentation, String tag) {
	}

	@Transactional
	public TaggedPresentation createPresentation(Actor actor, UUID productId, PresentationChanges input,
			String ifMatch) {
		ProductRow product = lockProduct(productId);
		requireMatch(product, ifMatch);
		String reference = input.reference().strip();
		requireFreeReference(reference, null);
		UUID id = insert("""
				insert into catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
				values (:productId, :reference, :shortName, :packaging, :unitsPerBox, :sortOrder)
				returning presentation_id
				""", new MapSqlParameterSource("productId", productId).addValue("reference", reference)
			.addValue("shortName", input.shortName().strip())
			.addValue("packaging", blankToNull(input.packaging()))
			.addValue("unitsPerBox", input.unitsPerBox())
			.addValue("sortOrder", Objects.requireNonNullElse(input.sortOrder(), 0)), UUID.class);
		bump(productId, actor);
		PresentationView created = catalog.presentation(id).orElseThrow();
		record(actor, "presentation.create", "presentation", id.toString(), null, presentation(created, productId));
		return new TaggedPresentation(created, CatalogViews.tag(product.version() + 1));
	}

	@Transactional
	public TaggedPresentation updatePresentation(Actor actor, UUID presentationId, PresentationChanges changes,
			String ifMatch) {
		UUID productId = jdbc
			.query("select product_id from catalog.presentation where presentation_id = :id",
					new MapSqlParameterSource("id", presentationId), (rs, row) -> rs.getObject(1, UUID.class))
			.stream()
			.findFirst()
			.orElseThrow(() -> notFound("la presentación"));
		ProductRow product = lockProduct(productId);
		requireMatch(product, ifMatch);
		PresentationView current = catalog.presentation(presentationId).orElseThrow();
		String reference = changes.reference() == null ? current.reference() : changes.reference().strip();
		if (!reference.equals(current.reference())) {
			requireFreeReference(reference, presentationId);
		}
		jdbc.update("""
				update catalog.presentation
				set reference = :reference, short_name = :shortName, packaging = :packaging,
				    units_per_box = :unitsPerBox, sort_order = :sortOrder, is_active = :active,
				    version = version + 1, updated_at = :now
				where presentation_id = :id
				""", new MapSqlParameterSource("id", presentationId).addValue("reference", reference)
			.addValue("shortName", changes.shortName() == null ? current.shortName() : changes.shortName().strip())
			.addValue("packaging", changes.setPackaging() ? blankToNull(changes.packaging()) : current.packaging())
			.addValue("unitsPerBox", Objects.requireNonNullElse(changes.unitsPerBox(), current.unitsPerBox()))
			.addValue("sortOrder", Objects.requireNonNullElse(changes.sortOrder(), current.sortOrder()))
			.addValue("active", Objects.requireNonNullElse(changes.isActive(), current.isActive()))
			.addValue("now", now()));
		bump(productId, actor);
		PresentationView updated = catalog.presentation(presentationId).orElseThrow();
		record(actor, "presentation.update", "presentation", presentationId.toString(),
				presentation(current, productId), presentation(updated, productId));
		return new TaggedPresentation(updated, CatalogViews.tag(product.version() + 1));
	}

	private static Map<String, Object> presentation(PresentationView presentation, UUID productId) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("productId", productId);
		values.put("reference", presentation.reference());
		values.put("shortName", presentation.shortName());
		values.put("packaging", presentation.packaging());
		values.put("unitsPerBox", presentation.unitsPerBox());
		values.put("sortOrder", presentation.sortOrder());
		values.put("isActive", presentation.isActive());
		return values;
	}

	// ----- Imágenes (HU-STO-001) -----

	@Transactional
	public ImageView addImage(Actor actor, UUID productId, UUID fileId, UUID presentationId, int sortOrder) {
		lockProduct(productId);
		if (presentationId != null && count("""
				select count(*) from catalog.presentation where presentation_id = :presentationId and product_id = :productId
				""", Map.of("presentationId", presentationId, "productId", productId)) == 0) {
			throw unprocessable("presentation_not_in_product", "La presentación no es de este producto",
					"Elige una presentación del mismo producto o deja la imagen para el producto en general.");
		}
		if (count("select count(*) from catalog.product_image where stored_file_id = :fileId",
				Map.of("fileId", fileId)) > 0) {
			throw conflict("file_already_used", "Esa imagen ya está en un producto",
					"Sube el archivo de nuevo para usarlo en otro producto.");
		}
		files.attach(fileId, IMAGE_CATEGORY);
		long id = insert("""
				insert into catalog.product_image (product_id, presentation_id, stored_file_id, sort_order)
				values (:productId, :presentationId, :fileId, :sortOrder) returning product_image_id
				""", new MapSqlParameterSource("productId", productId).addValue("presentationId", presentationId)
			.addValue("fileId", fileId)
			.addValue("sortOrder", sortOrder), Long.class);
		touch(productId);
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("productId", productId);
		values.put("fileId", fileId);
		values.put("presentationId", presentationId);
		values.put("sortOrder", sortOrder);
		record(actor, "product_image.add", "product_image", Long.toString(id), null, values);
		String url = files.publicUrl(fileId).orElse(null);
		return new ImageView(id, fileId, presentationId, url, sortOrder);
	}

	/** Retira la imagen: la fila se conserva con removed_at para la app de campo, y el archivo se retira en storage. */
	@Transactional
	public void removeImage(Actor actor, UUID productId, long imageId) {
		List<Map<String, Object>> rows = jdbc.queryForList("""
				select stored_file_id, removed_at from catalog.product_image
				where product_image_id = :imageId and product_id = :productId for update
				""", new MapSqlParameterSource("imageId", imageId).addValue("productId", productId));
		if (rows.isEmpty()) {
			throw notFound("la imagen");
		}
		if (rows.getFirst().get("removed_at") != null) {
			return;
		}
		UUID fileId = (UUID) rows.getFirst().get("stored_file_id");
		jdbc.update("update catalog.product_image set removed_at = :now, updated_at = :now where product_image_id = :id",
				new MapSqlParameterSource("id", imageId).addValue("now", now()));
		touch(productId);
		files.remove(fileId, actor.userId(), actor.ip());
		record(actor, "product_image.remove", "product_image", Long.toString(imageId), Map.of("fileId", fileId),
				null);
	}

	// ----- Apoyo -----

	private record ProductRow(UUID productId, long brandId, long segmentId, String commercialName, String slug,
			String description, boolean active, int version) {
	}

	private ProductRow lockProduct(UUID productId) {
		return jdbc.query("""
				select product_id, brand_id, segment_id, commercial_name, slug, description, is_active, version
				from catalog.product where product_id = :id for update
				""", new MapSqlParameterSource("id", productId),
				(rs, row) -> new ProductRow(rs.getObject("product_id", UUID.class), rs.getLong("brand_id"),
						rs.getLong("segment_id"), rs.getString("commercial_name"), rs.getString("slug"),
						rs.getString("description"), rs.getBoolean("is_active"), rs.getInt("version")))
			.stream()
			.findFirst()
			.orElseThrow(CatalogService::notFound);
	}

	/** Sin If-Match, 428; con uno que no es el actual, 412. */
	private static void requireMatch(ProductRow product, String ifMatch) {
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta el If-Match",
					"Manda el ETag del producto que leíste, para no pisar cambios de otra persona.");
		}
		if (!"*".equals(ifMatch.strip()) && !CatalogViews.tag(product.version()).equals(ifMatch.strip())) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed",
					"Alguien cambió este producto",
					"El producto o sus presentaciones cambiaron mientras lo editabas. Vuelve a cargarlo.");
		}
	}

	/** Le sube la versión al producto: cambió él o una de sus presentaciones. */
	private void bump(UUID productId, Actor actor) {
		jdbc.update("""
				update catalog.product set version = version + 1, updated_by = :userId, updated_at = :now
				where product_id = :id
				""", new MapSqlParameterSource("id", productId).addValue("userId", actor.userId())
			.addValue("now", now()));
	}

	/** Marca el producto como cambiado para el catálogo sin internet, sin subirle la versión. */
	private void touch(UUID productId) {
		jdbc.update("update catalog.product set updated_at = :now where product_id = :id",
				new MapSqlParameterSource("id", productId).addValue("now", now()));
	}

	private java.util.Optional<Map<String, Object>> lockRow(String table, long id) {
		return jdbc
			.queryForList("select * from catalog." + table + " where " + table + "_id = :id for update",
					new MapSqlParameterSource("id", id))
			.stream()
			.findFirst();
	}

	private void requireLine(int lineId) {
		if (count("select count(*) from catalog.product_line where product_line_id = :id", Map.of("id", lineId)) == 0) {
			throw unprocessable("unknown_line", "La línea no existe", "Elige confitería, comida o aseo.");
		}
	}

	private void requireExists(String table, long id, String code, String title) {
		if (count("select count(*) from catalog." + table + " where " + table + "_id = :id", Map.of("id", id)) == 0) {
			throw unprocessable(code, title, "Revisa que exista antes de usarla.");
		}
	}

	/** El nombre no se repite dentro de su padre, sin importar mayúsculas. */
	private void requireFreeName(String table, String parentColumn, long parentId, String name, Long exceptId) {
		long taken = count("select count(*) from catalog." + table + " where " + parentColumn + " = :parentId"
				+ " and lower(name) = lower(:name) and (cast(:exceptId as bigint) is null or " + table
				+ "_id <> :exceptId)", parameters("parentId", parentId, "name", name, "exceptId", exceptId));
		if (taken > 0) {
			throw conflict(table + "_name_taken", "Ese nombre ya existe", "Ya hay uno llamado \"" + name + "\" ahí.");
		}
	}

	private void requirePartnerFree(String name, String code, Long exceptId) {
		if (name != null && count("""
				select count(*) from catalog.partner
				where lower(name) = lower(:name) and (cast(:exceptId as bigint) is null or partner_id <> :exceptId)
				""", parameters("name", name, "exceptId", exceptId)) > 0) {
			throw conflict("partner_name_taken", "Ese aliado ya existe", "Ya hay un aliado llamado \"" + name + "\".");
		}
		if (code != null && count("""
				select count(*) from catalog.partner
				where code = :code and (cast(:exceptId as bigint) is null or partner_id <> :exceptId)
				""", parameters("code", code, "exceptId", exceptId)) > 0) {
			throw conflict("partner_code_taken", "Ese código ya existe", "Otro aliado ya tiene el código " + code + ".");
		}
	}

	private void requireFreeSlug(String slug, UUID exceptId) {
		if (count("""
				select count(*) from catalog.product
				where slug = :slug and (cast(:exceptId as uuid) is null or product_id <> :exceptId)
				""", parameters("slug", slug, "exceptId", exceptId)) > 0) {
			throw conflict("product_slug_taken", "Esa dirección ya la usa otro producto",
					"Cambia el texto de la URL, por ejemplo agregándole la marca.");
		}
	}

	private void requireFreeReference(String reference, UUID exceptId) {
		if (count("""
				select count(*) from catalog.presentation
				where reference = :reference and (cast(:exceptId as uuid) is null or presentation_id <> :exceptId)
				""", parameters("reference", reference, "exceptId", exceptId)) > 0) {
			throw conflict("presentation_reference_taken", "Esa referencia ya existe",
					"Cada presentación tiene su propia referencia del ERP.");
		}
	}

	/** El id que devuelve un insert ... returning; nunca es null. */
	private <T> T insert(String sql, MapSqlParameterSource params, Class<T> type) {
		return Objects.requireNonNull(jdbc.queryForObject(sql, params, type), "El insert no devolvió el id");
	}

	private long count(String sql, Map<String, ?> params) {
		Long value = jdbc.queryForObject(sql, params, Long.class);
		return value == null ? 0 : value;
	}

	private static MapSqlParameterSource parameters(Object... pairs) {
		MapSqlParameterSource params = new MapSqlParameterSource();
		for (int i = 0; i < pairs.length; i += 2) {
			params.addValue((String) pairs[i], pairs[i + 1]);
		}
		return params;
	}

	private long count(String sql, MapSqlParameterSource params) {
		Long value = jdbc.queryForObject(sql, params, Long.class);
		return value == null ? 0 : value;
	}

	/** Todo cambio pasa por aquí: queda en la auditoría y vacía la caché de líneas y aliados del público. */
	private void record(Actor actor, String action, String entity, String id, Map<String, Object> before,
			Map<String, Object> after) {
		cache.invalidate();
		audit.record(actor.userId(), MODULE, action, entity, id, before == null ? null : json.writeValueAsString(before),
				after == null ? null : json.writeValueAsString(after), actor.ip());
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No encontramos " + what,
				"No existe en el catálogo.");
	}

	private static ApiException conflict(String code, String title, String detail) {
		return new ApiException(HttpStatus.CONFLICT, code, title, detail);
	}

	private static ApiException unprocessable(String code, String title, String detail) {
		return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, title, detail);
	}

}
