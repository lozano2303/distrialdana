package co.distrialdana.catalog.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.service.AccessTokens;

/**
 * HU-CAT-005: la app de campo baja el catálogo para verlo sin internet y luego solo lo que cambió (ADR-009). Cada
 * prueba arma su propio aliado y mira solo sus filas: la base es compartida y la primera descarga trae todo lo activo.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.catalog.cache-ttl=0s" })
@AutoConfigureMockMvc
class OfflineChangesTests {

	private static final String URI = "/api/v1/catalog/offline/changes";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private AccessTokens accessTokens;

	@Autowired
	private MutableClock clock;

	private String tag;

	private long partnerId;

	private long brandId;

	private long segmentId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = "zo" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		int lineId = jdbc.queryForObject("select product_line_id from catalog.product_line where code = 'food'",
				Integer.class);
		long categoryId = insertId(
				"insert into catalog.category (product_line_id, name) values (?, ?) returning category_id", lineId,
				"Enlatados " + tag);
		segmentId = insertId("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id",
				categoryId, "Atún " + tag);
		partnerId = insertId("""
				insert into catalog.partner (product_line_id, code, name, logo_file_id, sort_order)
				values (?, ?, ?, ?, 3) returning partner_id
				""", lineId, "C-" + tag, "Aliado Campo " + tag, UUID.randomUUID());
		brandId = insertId("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id", partnerId,
				"Marca " + tag);
	}

	private long insertId(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private UUID product(String name, String slug) {
		return jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug, description)
				values (?, ?, ?, ?, 'En aceite') returning product_id
				""", UUID.class, brandId, segmentId, name, slug + "-" + tag);
	}

	private UUID presentation(UUID productId, String reference, String shortName) {
		UUID id = jdbc.queryForObject("""
				insert into catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
				values (?, ?, ?, 'Lata de 170 g', 48, 1) returning presentation_id
				""", UUID.class, productId, reference + "-" + tag.substring(2, 8), shortName);
		jdbc.update("insert into catalog.presentation_stock (presentation_id, boxes_in_stock) values (?, 7)", id);
		return id;
	}

	private long image(UUID productId, UUID fileId) {
		return insertId("""
				insert into catalog.product_image (product_id, stored_file_id, sort_order)
				values (?, ?, 1) returning product_image_id
				""", productId, fileId);
	}

	/** La hora de la base, que es la que queda en updated_at. */
	private Instant dbNow() {
		return jdbc.queryForObject("select clock_timestamp()", Instant.class);
	}

	private String token(String... roles) {
		return "Bearer " + accessTokens.issue(UUID.randomUUID(), UUID.randomUUID(), List.of(roles), clock.instant());
	}

	private MvcTestResult page(String token, Instant since, Integer limit, String after) {
		var request = mvc.get().uri(URI).header(HttpHeaders.AUTHORIZATION, token);
		if (since != null) {
			request = request.param("since", since.toString());
		}
		if (limit != null) {
			request = request.param("limit", limit.toString());
		}
		if (after != null) {
			request = request.param("after", after);
		}
		return request.exchange();
	}

	/** Todas las páginas, una tras otra, como lo hace la app. */
	private List<Map<String, Object>> all(Instant since, int limit) {
		String advisor = token("sales_advisor");
		List<Map<String, Object>> items = new ArrayList<>();
		String after = null;
		do {
			MvcTestResult result = page(advisor, since, limit, after);
			assertThat(result).hasStatus(HttpStatus.OK);
			String body = body(result);
			List<Map<String, Object>> pageItems = JsonPath.read(body, "$.items");
			assertThat(pageItems).hasSizeLessThanOrEqualTo(limit);
			items.addAll(pageItems);
			after = JsonPath.read(body, "$.nextCursor");
		}
		while (after != null);
		return items;
	}

	private static Map<String, Object> find(List<Map<String, Object>> items, String entity, Object id) {
		return items.stream()
			.filter(item -> entity.equals(item.get("entity")) && String.valueOf(id).equals(item.get("id")))
			.reduce((first, second) -> second)
			.orElse(null);
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> data(Map<String, Object> item) {
		return (Map<String, Object>) item.get("data");
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Test
	void onlyAdvisorsAndMerchandisersDownloadTheCatalog() {
		assertThat(mvc.get().uri(URI).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(page(token("customer"), null, 1, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(page(token("admin"), null, 1, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(page(token("sales_advisor"), null, 1, null)).hasStatus(HttpStatus.OK);
		assertThat(page(token("merchandiser"), null, 1, null)).hasStatus(HttpStatus.OK);
	}

	@Test
	void theFirstDownloadBringsOnlyWhatIsActiveWithoutPricesOrStock() {
		UUID tuna = product("Atún en aceite " + tag, "atun-en-aceite");
		UUID can = presentation(tuna, "REF-T1", "ATUN ACEITE 170G");
		UUID imageFile = UUID.randomUUID();
		long imageId = image(tuna, imageFile);
		UUID unnamed = product(null, "sin-nombre");
		presentation(unnamed, "REF-T2", "SARDINA 425G");
		UUID gone = product("Retirado " + tag, "retirado");
		jdbc.update("update catalog.product set is_active = false where product_id = ?", gone);
		long removedImage = image(tuna, UUID.randomUUID());
		jdbc.update("update catalog.product_image set removed_at = now() where product_image_id = ?", removedImage);

		List<Map<String, Object>> items = all(null, 100);

		assertThat(items).allSatisfy(item -> assertThat(item.get("action")).isEqualTo("upsert"));
		assertThat(items).extracting(item -> (String) item.get("changedAt")).isSortedAccordingTo(
				(a, b) -> Instant.parse(a).compareTo(Instant.parse(b)));
		assertThat(data(find(items, "partner", partnerId))).containsEntry("name", "Aliado Campo " + tag)
			.containsEntry("code", "C-" + tag)
			.containsEntry("sortOrder", 3)
			.containsKeys("lineId", "logoFileId");
		assertThat(data(find(items, "segment", segmentId))).containsEntry("name", "Atún " + tag);
		assertThat(data(find(items, "brand", brandId))).containsEntry("partnerId", (int) partnerId);
		assertThat(data(find(items, "product", tuna))).containsEntry("name", "Atún en aceite " + tag)
			.containsEntry("slug", "atun-en-aceite-" + tag)
			.containsEntry("description", "En aceite")
			.containsEntry("brandId", (int) brandId)
			.doesNotContainKeys("price", "stock", "boxesInStock");
		// Sin nombre comercial, el de su primera presentación
		assertThat(data(find(items, "product", unnamed))).containsEntry("name", "SARDINA 425G");
		assertThat(data(find(items, "presentation", can))).containsEntry("shortName", "ATUN ACEITE 170G")
			.containsEntry("unitsPerBox", 48)
			.containsEntry("packaging", "Lata de 170 g")
			.doesNotContainKeys("price", "stock", "boxesInStock", "availableBoxes");
		assertThat(data(find(items, "product_image", imageId))).containsEntry("fileId", imageFile.toString())
			.containsEntry("productId", tuna.toString());
		assertThat(find(items, "product", gone)).isNull();
		assertThat(find(items, "product_image", removedImage)).isNull();
		assertThat(find(items, "line", 1)).isNotNull();
	}

	@Test
	void withSinceComeTheEditsAndWhatWasTakenAway() {
		UUID tuna = product("Atún " + tag, "atun");
		UUID can = presentation(tuna, "REF-S1", "ATUN 170G");
		UUID other = presentation(tuna, "REF-S2", "ATUN 354G");
		long imageId = image(tuna, UUID.randomUUID());
		UUID untouched = product("Sin cambios " + tag, "sin-cambios");
		Instant since = dbNow();

		jdbc.update("update catalog.product set commercial_name = ?, updated_at = now() where product_id = ?",
				"Atún lomitos " + tag, tuna);
		jdbc.update("update catalog.presentation set is_active = false, updated_at = now() where presentation_id = ?",
				other);
		jdbc.update("""
				update catalog.product_image set removed_at = now(), updated_at = now() where product_image_id = ?
				""", imageId);
		jdbc.update("update catalog.brand set is_active = false, updated_at = now() where brand_id = ?", brandId);

		List<Map<String, Object>> items = all(since, 100);

		assertThat(find(items, "product", tuna)).containsEntry("action", "upsert");
		assertThat(data(find(items, "product", tuna))).containsEntry("name", "Atún lomitos " + tag);
		assertThat(find(items, "presentation", other)).containsEntry("action", "remove").containsEntry("data", null);
		assertThat(find(items, "product_image", imageId)).containsEntry("action", "remove");
		assertThat(find(items, "brand", brandId)).containsEntry("action", "remove");
		assertThat(find(items, "presentation", can)).isNull();
		assertThat(find(items, "product", untouched)).isNull();
		assertThat(find(items, "partner", partnerId)).isNull();
	}

	@Test
	void pagesNeitherRepeatNorLoseChanges() {
		Instant since = dbNow();
		for (int i = 0; i < 12; i++) {
			presentation(product("Producto " + i + " " + tag, "producto-" + i), "REF-P" + i, "PROD " + i);
		}

		List<Map<String, Object>> byTwo = all(since, 2);
		List<Map<String, Object>> atOnce = all(since, 100);

		List<String> keys = byTwo.stream().map(item -> item.get("entity") + ":" + item.get("id")).toList();
		assertThat(keys).doesNotHaveDuplicates();
		assertThat(keys).containsExactlyElementsOf(
				atOnce.stream().map(item -> item.get("entity") + ":" + item.get("id")).toList());
		assertThat(keys).filteredOn(key -> key.startsWith("product:")).hasSizeGreaterThanOrEqualTo(12);

		// Sin limit, de a 20
		MvcTestResult first = page(token("merchandiser"), since, null, null);
		assertThat(first).bodyJson()
			.hasPathSatisfying("$.items.length()", size -> size.assertThat().isEqualTo(20))
			.hasPathSatisfying("$.nextCursor", cursor -> cursor.assertThat().isNotNull());
	}

	@Test
	void serverTimeLeavesTwoMinutesOfMargin() {
		// Redonda, para comparar exacto; cerca de la real, para que el token siga vigente
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		clock.set(now);
		MvcTestResult result = page(token("sales_advisor"), Instant.now(), 5, null);
		assertThat(result).hasStatus(HttpStatus.OK);
		String serverTime = JsonPath.read(body(result), "$.serverTime");
		assertThat(Instant.parse(serverTime)).isEqualTo(now.minus(Duration.ofMinutes(2)));
	}

	@Test
	void badParametersAreRejected() {
		String advisor = token("sales_advisor");
		assertThat(mvc.get().uri(URI).param("since", "ayer").header(HttpHeaders.AUTHORIZATION, advisor).exchange())
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(page(advisor, null, 10, "no-es-un-cursor")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(page(advisor, null, 0, null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(page(advisor, null, 101, null)).hasStatus(HttpStatus.BAD_REQUEST);
	}

}
