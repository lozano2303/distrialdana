package co.distrialdana.storage.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Las categorías de archivo y sus reglas: tipos, tamaño y plazos (storage.file_category). Se cargan con una migración,
 * así que se leen una vez y se guardan en memoria.
 */
@Component
class FileCategories {

	/** Quién sube cada categoría. Vacío: nadie por la API (la plataforma genera el PDF de las órdenes). */
	private static final Map<String, Set<String>> UPLOADERS = Map.of("catalog_image", Set.of("admin"),
			"erp_report", Set.of("admin"), "purchase_order_document", Set.of());

	/** Quién ve los archivos privados de cada categoría, además de quien los subió (RNF-PRI-04). */
	private static final Map<String, Set<String>> READERS = Map.of("resume", Set.of("admin", "human_resources"),
			"pqrsf_attachment", Set.of("admin", "human_resources"), "purchase_order_document",
			Set.of("admin", "treasury"), "erp_report", Set.of("admin"));

	record Category(short id, String code, boolean isPublic, long maxSizeBytes, Integer purgeAfterUploadDays,
			Integer purgeAfterReplacedDays, Set<String> mediaTypes) {

		Category {
			mediaTypes = Set.copyOf(mediaTypes);
		}

		/** null: cualquier cuenta con sesión (y su correo ya está verificado: sin eso no se entra). */
		Set<String> uploaders() {
			return UPLOADERS.get(code);
		}

		Set<String> readers() {
			return READERS.getOrDefault(code, Set.of("admin"));
		}

	}

	private final NamedParameterJdbcTemplate jdbc;

	private volatile Map<String, Category> byCode;

	FileCategories(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	Optional<Category> find(String code) {
		return Optional.ofNullable(all().get(code));
	}

	private Map<String, Category> all() {
		Map<String, Category> loaded = byCode;
		if (loaded == null) {
			loaded = load();
			byCode = loaded;
		}
		return loaded;
	}

	private Map<String, Category> load() {
		Map<String, Set<String>> types = new HashMap<>();
		jdbc.query("""
				select c.code, t.media_type from storage.file_category c
				join storage.file_category_media_type t on t.file_category_id = c.file_category_id
				""", Map.of(), (java.sql.ResultSet rs) -> {
			types.computeIfAbsent(rs.getString("code"), code -> new HashSet<>()).add(rs.getString("media_type"));
		});
		Map<String, Category> categories = new HashMap<>();
		jdbc.query("""
				select file_category_id, code, is_public, max_size_bytes, purge_after_upload_days, purge_after_replaced_days
				from storage.file_category
				""", Map.of(), (java.sql.ResultSet rs) -> {
			String code = rs.getString("code");
			categories.put(code,
					new Category(rs.getShort("file_category_id"), code, rs.getBoolean("is_public"),
							rs.getLong("max_size_bytes"), rs.getObject("purge_after_upload_days", Integer.class),
							rs.getObject("purge_after_replaced_days", Integer.class),
							types.getOrDefault(code, Set.of())));
		});
		return Map.copyOf(categories);
	}

}
