package co.distrialdana.catalog.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.storage.StoredFiles;
import co.distrialdana.storage.service.FileService;
import co.distrialdana.storage.service.FileViews.Viewer;

/**
 * HU-CAT-001 a 003: recorrer por línea y aliado, ver el detalle con lo agotado y buscar sin tildes. Cada prueba arma
 * su propio aliado con un nombre único, para no depender de las demás. Los datos entran directo a la base, sin pasar
 * por la administración que vacía la caché de líneas y aliados: por eso aquí va apagada.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.catalog.cache-ttl=0s" })
@AutoConfigureMockMvc
class CatalogControllerTests {

	private static final String BASE = "/api/v1/catalog";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private MutableClock clock;

	@Autowired
	private FileService fileService;

	@Autowired
	private StoredFiles storedFiles;

	/** Texto único de cada prueba: va en los nombres para buscarlos sin chocar con otras pruebas. */
	private String tag;

	private long partnerId;

	private long brandId;

	private long categoryId;

	private long segmentId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = "zq" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		int lineId = line("confectionery");
		categoryId = insertId("insert into catalog.category (product_line_id, name) values (?, ?) returning category_id",
				lineId, "Galletería " + tag);
		segmentId = insertId("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id",
				categoryId, "Galletas dulces " + tag);
		partnerId = insertId(
				"insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id", lineId,
				"Aliado Pruebas " + tag);
		brandId = insertId("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id", partnerId,
				"Marca Ñandú " + tag);
	}

	private int line(String code) {
		return jdbc.queryForObject("select product_line_id from catalog.product_line where code = ?", Integer.class,
				code);
	}

	private long insertId(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private UUID product(String name, String slug) {
		return jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug)
				values (?, ?, ?, ?) returning product_id
				""", UUID.class, brandId, segmentId, name, slug + "-" + tag);
	}

	private UUID presentation(UUID productId, String reference, String shortName, int boxes, int sortOrder) {
		UUID id = jdbc.queryForObject("""
				insert into catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
				values (?, ?, ?, 'Paquete de 6 unidades', 24, ?) returning presentation_id
				""", UUID.class, productId, reference + "-" + tag.substring(2, 8), shortName, sortOrder);
		jdbc.update("insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock) values (?, 1, ?)", id,
				boxes);
		return id;
	}

	/** Personal interno: sin escoger agencia ve la suma de las cajas. Lo del cliente está en {@link AgencyStockTests}. */
	private String token() {
		return "Bearer " + testSessions.issue(UUID.randomUUID(), List.of("sales_advisor"),
				clock.instant());
	}

	@Test
	void linesArePublicAndBringTheirClassification() {
		assertThat(mvc.get().uri(BASE + "/lines").exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].code",
					codes -> codes.assertThat().asList().containsExactly("confectionery", "food", "cleaning"))
			.hasPathSatisfying("$.items[0].categories[?(@.name == 'Galletería " + tag + "')].segments[0].name",
					names -> names.assertThat().asList().containsExactly("Galletas dulces " + tag));
	}

	@Test
	void aPartnerOnlyBringsTheCategoriesWhereItHasProducts() {
		long emptyCategory = insertId(
				"insert into catalog.category (product_line_id, name) values (?, ?) returning category_id",
				line("confectionery"), "Vacía " + tag);
		insertId("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id", emptyCategory,
				"Sin productos " + tag);
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);
		presentation(product("Galletas de coco " + tag, "galletas-de-coco"), "REF-B", "GALL COCO X6", 10, 1);

		// Con el aliado, cada categoría trae cuántos productos suyos tiene (las etiquetas de E2)
		assertThat(mvc.get().uri(BASE + "/lines?partnerId=" + partnerId).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].code", codes -> codes.assertThat().asList().containsExactly("confectionery"))
			.hasPathSatisfying("$.items[0].categories[*].categoryId",
					ids -> ids.assertThat().asList().containsExactly((int) categoryId))
			.hasPathSatisfying("$.items[0].categories[0].productCount", n -> n.assertThat().isEqualTo(2));
		assertThat(mvc.get().uri(BASE + "/lines").exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.doesNotHavePath("$.items[0].categories[0].productCount");
	}

	@Test
	void partnersOfALineComeWithTheirBrands() {
		assertThat(mvc.get().uri(BASE + "/partners?lineId=" + line("confectionery")).exchange())
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[?(@.partnerId == " + partnerId + ")].brands[0].name",
					names -> names.assertThat().asList().containsExactly("Marca Ñandú " + tag));
		assertThat(mvc.get().uri(BASE + "/partners?lineId=" + line("cleaning")).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[?(@.partnerId == " + partnerId + ")]",
					found -> found.assertThat().asList().isEmpty());
	}

	/** Un logo o un aliado que cambia se ve al instante en el navegador; solo el CDN guarda la lista unos minutos. */
	@Test
	void theBrowserAlwaysAsksAgainForPartnersAndLines() {
		assertThat(mvc.get().uri(BASE + "/partners").exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.CACHE_CONTROL, "max-age=0, public, s-maxage=300");
		assertThat(mvc.get().uri(BASE + "/lines").exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.CACHE_CONTROL, "max-age=0, public, s-maxage=300");
	}

	@Test
	void browsingByPartnerAndCategoryHidesInactiveProducts() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);
		UUID inactive = product("Galletas retiradas " + tag, "galletas-retiradas");
		presentation(inactive, "REF-B", "GALL RETIRADAS", 10, 1);
		jdbc.update("update catalog.product set is_active = false where product_id = ?", inactive);
		product("Sin presentaciones " + tag, "sin-presentaciones");

		assertThat(mvc.get()
			.uri(BASE + "/products?partnerId={p}&categoryId={c}", partnerId, categoryId)
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name",
					names -> names.assertThat().asList().containsExactly("Galletas de avena " + tag))
			.hasPathSatisfying("$.page.totalElements", total -> total.assertThat().isEqualTo(1));
	}

	@Test
	void anInactivePartnerHidesAllItsProducts() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);
		jdbc.update("update catalog.partner set is_active = false where partner_id = ?", partnerId);

		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty());
	}

	@Test
	void searchIgnoresAccentsAndCaseAndCrossesEveryField() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);

		for (String q : List.of("GALLETAS " + tag, "galletería " + tag, "galleteria " + tag, "nandu " + tag,
				"aliado pruebas " + tag, "dulces " + tag, "avena x6 " + tag)) {
			assertThat(mvc.get().uri(BASE + "/products?q={q}", q).exchange()).as(q)
				.hasStatus(HttpStatus.OK)
				.bodyJson()
				.hasPathSatisfying("$.items[*].name",
						names -> names.assertThat().asList().containsExactly("Galletas de avena " + tag));
		}
	}

	@Test
	void searchForgivesATypoInWordsOfFourLettersOrMore() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);

		for (String q : List.of("gallletas " + tag, "avenna " + tag)) {
			assertThat(mvc.get().uri(BASE + "/products?q={q}", q).exchange()).as(q)
				.hasStatus(HttpStatus.OK)
				.bodyJson()
				.hasPathSatisfying("$.items[*].name",
						names -> names.assertThat().asList().containsExactly("Galletas de avena " + tag));
		}
		// Con menos de 4 letras no adivina: "dex" no es "de"
		assertThat(mvc.get().uri(BASE + "/products?q={q}", "dex " + tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty());
	}

	@Test
	void typoToleranceIsOnlyAFallbackWhenNothingMatchesExactly() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);
		presentation(product("Galletas de avenna " + tag, "galletas-de-avenna"), "REF-B", "GALL AVENNA X6", 10, 1);

		// "avena" está tal cual en un producto: no trae lo que solo se le parece (la búsqueda por parecido es cara)
		assertThat(mvc.get().uri(BASE + "/products?q={q}", "avena " + tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name",
					names -> names.assertThat().asList().containsExactly("Galletas de avena " + tag))
			.hasPathSatisfying("$.page.totalElements", total -> total.assertThat().isEqualTo(1));
		// Sin nada exacto, sí perdona el error
		assertThat(mvc.get().uri(BASE + "/products?q={q}", "avenaa " + tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name",
					names -> names.assertThat().asList().contains("Galletas de avena " + tag));
		// Después de la última página de lo exacto, la lista sigue vacía y el total es el de lo exacto
		assertThat(mvc.get().uri(BASE + "/products?q={q}&page=3", "avena " + tag).exchange())
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty())
			.hasPathSatisfying("$.page.totalElements", total -> total.assertThat().isEqualTo(1));
	}

	@Test
	void productsWhoseNameMatchesComeFirst() {
		presentation(product("Arroz con " + tag, "arroz"), "REF-A", "ARROZ 500G", 10, 1);
		presentation(product("Pasta larga", "pasta"), "REF-B", "PASTA " + tag.toUpperCase(), 10, 1);
		presentation(product("Avena " + tag, "avena"), "REF-C", "AVENA 500G", 10, 1);

		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name", names -> names.assertThat()
				.asList()
				.containsExactly("Arroz con " + tag, "Avena " + tag, "Pasta larga"));
		assertThat(mvc.get().uri(BASE + "/products?q={q}&sort=name,desc", tag).exchange())
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name", names -> names.assertThat()
				.asList()
				.containsExactly("Pasta larga", "Avena " + tag, "Arroz con " + tag));
	}

	/** El texto de búsqueda está guardado en el producto: tiene que seguir los cambios de la clasificación. */
	@Test
	void searchFollowsRenamesOfBrandPartnerCategoryAndSegment() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);
		jdbc.update("update catalog.brand set name = ? where brand_id = ?", "Marca Kiwi " + tag, brandId);
		jdbc.update("update catalog.partner set name = ? where partner_id = ?", "Aliado Mango " + tag, partnerId);
		jdbc.update("update catalog.category set name = ? where category_id = ?", "Bizcochería " + tag, categoryId);
		jdbc.update("update catalog.segment set name = ? where segment_id = ?", "Saladitas " + tag, segmentId);

		for (String q : List.of("kiwi " + tag, "mango " + tag, "bizcocheria " + tag, "saladitas " + tag)) {
			assertFound(q, "Galletas de avena " + tag);
		}
		for (String q : List.of("nandu " + tag, "pruebas " + tag, "galleteria " + tag, "dulces " + tag)) {
			assertFound(q);
		}
	}

	@Test
	void searchFollowsTheProductAndItsPresentations() {
		UUID productId = product("Galletas de coco " + tag, "galletas-de-coco");
		presentation(productId, "REF-A", "GALL COCO X6", 10, 1);
		jdbc.update("update catalog.product set commercial_name = ? where product_id = ?", "Bizcochos de mora " + tag,
				productId);
		jdbc.update("update catalog.presentation set short_name = 'BIZC MORA X6' where product_id = ?", productId);
		assertFound("mora " + tag, "Bizcochos de mora " + tag);
		assertFound("coco " + tag);

		UUID extra = presentation(productId, "REF-B", "LATA MANÍ X12", 10, 2);
		assertFound("mani " + tag, "Bizcochos de mora " + tag);
		assertFound("ref-b " + tag.substring(2, 8), "Bizcochos de mora " + tag);
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", extra);
		assertFound("mani " + tag);
	}

	/** Una actualización que no cambia nada (como la que podría mandar el ERP) no reescribe el producto. */
	@Test
	void anUpdateThatChangesNothingDoesNotRewriteTheSearchText() {
		UUID productId = product("Galletas de coco " + tag, "galletas-de-coco");
		UUID presentationId = presentation(productId, "REF-A", "GALL COCO X6", 10, 1);
		String before = jdbc.queryForObject("select xmin::text from catalog.product where product_id = ?", String.class,
				productId);

		jdbc.update("""
				update catalog.presentation
				set short_name = short_name, reference = reference, is_active = is_active, product_id = product_id
				where presentation_id = ?
				""", presentationId);

		assertThat(jdbc.queryForObject("select xmin::text from catalog.product where product_id = ?", String.class,
				productId)).isEqualTo(before);
		jdbc.update("update catalog.presentation set short_name = 'GALL MANI X6' where presentation_id = ?",
				presentationId);
		assertFound("mani " + tag, "Galletas de coco " + tag);
	}

	@Test
	void aPageAfterTheLastStillTellsTheTotal() {
		presentation(product("Arroz con " + tag, "arroz"), "REF-A", "ARROZ 500G", 10, 1);
		presentation(product("Avena " + tag, "avena"), "REF-B", "AVENA 500G", 10, 1);

		assertThat(mvc.get().uri(BASE + "/products?q={q}&page=5&size=1", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty())
			.hasPathSatisfying("$.page.totalElements", total -> total.assertThat().isEqualTo(2))
			.hasPathSatisfying("$.page.totalPages", pages -> pages.assertThat().isEqualTo(2));
		assertThat(mvc.get().uri(BASE + "/products?q={q}&page=1&size=1", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name", names -> names.assertThat().asList().containsExactly("Avena " + tag))
			.hasPathSatisfying("$.page.totalElements", total -> total.assertThat().isEqualTo(2));
	}

	private void assertFound(String q, String... names) {
		assertThat(mvc.get().uri(BASE + "/products?q={q}", q).exchange()).as(q)
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name", found -> found.assertThat().asList().containsExactly((Object[]) names));
	}

	@Test
	void noMatchesGiveAnEmptyList() {
		assertThat(mvc.get().uri(BASE + "/products?q={q}", "no-existe-" + tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty())
			.hasPathSatisfying("$.page.totalElements", total -> total.assertThat().isEqualTo(0));
	}

	@Test
	void likeWildcardsAreSearchedLiterally() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);

		assertThat(mvc.get().uri(BASE + "/products?q={q}", "%" + tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty());
	}

	@Test
	void badParametersAreRejected() {
		assertThat(mvc.get().uri(BASE + "/products?size=0").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(BASE + "/products?sort=price,asc").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(BASE + "/products?q={q}", "x".repeat(81)).exchange())
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(BASE + "/products?lineId=abc").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(BASE + "/products/no-es-uuid").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void withoutASessionTheDetailOnlySaysWhatIsSoldOut() {
		UUID productId = product("Galletas de avena " + tag, "galletas-de-avena");
		presentation(productId, "REF-B", "GALL AVENA X12", 0, 2);
		presentation(productId, "REF-A", "GALL AVENA X6", 7, 1);

		assertThat(mvc.get().uri(BASE + "/product-pages/{slug}", "galletas-de-avena-" + tag).exchange())
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.brand.name", name -> name.assertThat().isEqualTo("Marca Ñandú " + tag))
			.hasPathSatisfying("$.presentations[*].shortName",
					names -> names.assertThat().asList().containsExactly("GALL AVENA X6", "GALL AVENA X12"))
			.hasPathSatisfying("$.presentations[*].soldOut",
					soldOut -> soldOut.assertThat().asList().containsExactly(false, true))
			.doesNotHavePath("$.presentations[0].availableBoxes");
	}

	@Test
	void theStaffSeesTheAvailableBoxesInTheDetail() {
		UUID productId = product("Galletas de avena " + tag, "galletas-de-avena");
		UUID presentationId = presentation(productId, "REF-A", "GALL AVENA X6", 7, 1);
		reserve(presentationId, 2, "in_cart", clock.instant().plusSeconds(300));
		reserve(presentationId, 1, "in_review", null);
		reserve(presentationId, 3, "in_cart", clock.instant().minusSeconds(1));

		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).header(HttpHeaders.AUTHORIZATION, token())
			.exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.ETAG, "\"0\"")
			.bodyJson()
			.hasPathSatisfying("$.presentations[0].availableBoxes", boxes -> boxes.assertThat().isEqualTo(4));
		assertThat(mvc.get()
			.uri(BASE + "/presentations/{id}/availability", presentationId)
			.header(HttpHeaders.AUTHORIZATION, token())
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.availableBoxes", boxes -> boxes.assertThat().isEqualTo(4))
			.hasPathSatisfying("$.soldOut", soldOut -> soldOut.assertThat().isEqualTo(false));
	}

	/**
	 * El ETag es la versión del producto (para el If-Match del panel), pero las cajas cambian sin cambiar la versión:
	 * la respuesta no se guarda y un If-None-Match con la versión nunca da 304 (vacío) con lo agotado viejo.
	 */
	@Test
	void theDetailIsNeverAnsweredFromACacheBecauseTheBoxesChange() {
		UUID productId = product("Galletas de avena " + tag, "galletas-de-avena");
		UUID presentationId = presentation(productId, "REF-A", "GALL AVENA X6", 7, 1);
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).header(HttpHeaders.AUTHORIZATION, token())
			.exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.ETAG, "\"0\"")
			.satisfies(result -> assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL))
				.contains("no-store"));

		jdbc.update("update catalog.presentation_stock set boxes_in_stock = 0 where presentation_id = ?", presentationId);

		assertThat(mvc.get()
			.uri(BASE + "/products/{id}", productId)
			.header(HttpHeaders.AUTHORIZATION, token())
			.header(HttpHeaders.IF_NONE_MATCH, "\"0\"")
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.presentations[0].availableBoxes", boxes -> boxes.assertThat().isEqualTo(0))
			.hasPathSatisfying("$.presentations[0].soldOut", soldOut -> soldOut.assertThat().isEqualTo(true));
	}

	private void reserve(UUID presentationId, int boxes, String status, Instant expiresAt) {
		boolean inCart = status.equals("in_cart");
		jdbc.update("""
				insert into catalog.stock_reservation
				  (presentation_id, agency_id, status, cart_id, quote_id, app_user_id, boxes, expires_at, in_review_since)
				values (?, 1, cast(? as catalog.reservation_status_enum), ?, ?, ?, ?, ?, ?)
				""", presentationId, status, inCart ? UUID.randomUUID() : null, inCart ? null : UUID.randomUUID(),
				UUID.randomUUID(), boxes, expiresAt == null ? null : java.sql.Timestamp.from(expiresAt),
				inCart ? null : java.sql.Timestamp.from(clock.instant()));
	}

	@Test
	void aProductWithoutCommercialNameShowsItsFirstPresentation() {
		UUID productId = product(null, "sin-nombre");
		presentation(productId, "REF-B", "PASTA 500G " + tag, 3, 2);
		presentation(productId, "REF-A", "PASTA 250G " + tag, 3, 1);

		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name",
					names -> names.assertThat().asList().containsExactly("PASTA 250G " + tag));
	}

	@Test
	void theBrandFiltersTheListAndABrandOfAnotherPartnerLeavesItEmpty() {
		presentation(product("Galletas de avena " + tag, "galletas-de-avena"), "REF-A", "GALL AVENA X6", 10, 1);
		long otherBrand = insertId("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id",
				partnerId, "Otra Marca " + tag);
		UUID other = jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug)
				values (?, ?, ?, ?) returning product_id
				""", UUID.class, otherBrand, segmentId, "Galletas de coco " + tag, "galletas-de-coco-" + tag);
		presentation(other, "REF-B", "GALL COCO X6", 10, 1);
		long foreignPartner = insertId(
				"insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id",
				line("food"), "Aliado Ajeno " + tag);
		long foreignBrand = insertId("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id",
				foreignPartner, "Marca Ajena " + tag);

		assertThat(mvc.get()
			.uri(BASE + "/products?partnerId={p}&brandId={b}", partnerId, otherBrand)
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].name",
					names -> names.assertThat().asList().containsExactly("Galletas de coco " + tag));
		assertThat(mvc.get()
			.uri(BASE + "/products?partnerId={p}&brandId={b}", partnerId, foreignBrand)
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items", items -> items.assertThat().asList().isEmpty());
	}

	@Test
	void theCardBringsItsCategorySegmentAndTheBoxOfTheMainPresentation() {
		UUID productId = product("Gomitas " + tag, "gomitas");
		UUID first = presentation(productId, "REF-A", "GOMITAS X12", 3, 1);
		UUID second = presentation(productId, "REF-B", "GOMITAS X50", 3, 2);
		jdbc.update("update catalog.presentation set units_per_box = 12 where presentation_id = ?", first);
		jdbc.update("update catalog.presentation set units_per_box = 6 where presentation_id = ?", second);

		// Sin imagen: la caja es la de la primera presentación activa
		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].categoryName", c -> c.assertThat().isEqualTo("Galletería " + tag))
			.hasPathSatisfying("$.items[0].segmentName", s -> s.assertThat().isEqualTo("Galletas dulces " + tag))
			.hasPathSatisfying("$.items[0].mainUnitsPerBox", u -> u.assertThat().isEqualTo(12));

		// La imagen principal es de la segunda: la caja también
		jdbc.update("insert into catalog.product_image (product_id, presentation_id, stored_file_id, sort_order) values (?, ?, ?, 0)",
				productId, second, upload("gomitas"));
		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].mainUnitsPerBox", u -> u.assertThat().isEqualTo(6));
	}

	@Test
	void aSoldOutProductIsMarkedInTheList() {
		presentation(product("Agotado " + tag, "agotado"), "REF-A", "AGOTADO X6", 0, 1);

		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].soldOut", soldOut -> soldOut.assertThat().isEqualTo(true));
	}

	@Test
	void theListSaysHowManyActivePresentationsAProductHas() {
		UUID productId = product("Chicles " + tag, "chicles");
		presentation(productId, "REF-A", "CHICLE X12", 3, 1);
		presentation(productId, "REF-B", "CHICLE X24", 3, 2);
		UUID retired = presentation(productId, "REF-C", "CHICLE X48", 3, 3);
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", retired);

		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].presentationCount", count -> count.assertThat().isEqualTo(2));
	}

	@Test
	void inactiveOrUnknownProductsAreNotFound() {
		UUID productId = product("Galletas de avena " + tag, "galletas-de-avena");
		presentation(productId, "REF-A", "GALL AVENA X6", 7, 1);
		jdbc.update("update catalog.brand set is_active = false where brand_id = ?", brandId);

		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri(BASE + "/product-pages/{slug}", "no-existe-" + tag).exchange())
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void imagesComeWithTheirPublicUrlAndTheMainOneGoesInTheList() {
		UUID productId = product("Galletas de avena " + tag, "galletas-de-avena");
		UUID presentationId = presentation(productId, "REF-A", "GALL AVENA X6", 7, 1);
		UUID general = upload("general");
		UUID ofPresentation = upload("presentacion");
		UUID removed = upload("retirada");
		jdbc.update("insert into catalog.product_image (product_id, presentation_id, stored_file_id, sort_order) values (?, ?, ?, 0)",
				productId, presentationId, ofPresentation);
		jdbc.update("insert into catalog.product_image (product_id, stored_file_id, sort_order) values (?, ?, 1)",
				productId, general);
		jdbc.update("""
				insert into catalog.product_image (product_id, stored_file_id, sort_order, removed_at)
				values (?, ?, 2, now())
				""", productId, removed);
		String generalUrl = storedFiles.publicUrl(general).orElseThrow();

		assertThat(storedFiles.publicUrls(List.of(general, ofPresentation, UUID.randomUUID()))).hasSize(2)
			.containsEntry(general, generalUrl);
		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].mainImageUrl", url -> url.assertThat().isEqualTo(generalUrl));
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.images[*].fileId", ids -> ids.assertThat()
				.asList()
				.containsExactly(ofPresentation.toString(), general.toString()))
			.hasPathSatisfying("$.images[0].presentationId",
					id -> id.assertThat().isEqualTo(presentationId.toString()));
	}

	@Test
	void thumbnailsFollowTheDetailOrderWithoutTheMainImagePresentation() {
		UUID productId = product("Tumix " + tag, "tumix");
		List<UUID> presentations = new ArrayList<>();
		List<String> urls = new ArrayList<>();
		for (int i = 1; i <= 5; i++) {
			UUID presentationId = presentation(productId, "REF-" + i, "TUMIX " + i, 3, 6 - i);
			presentations.add(presentationId);
			if (i == 4) {
				continue; // sin imagen propia: no sale miniatura
			}
			UUID file = upload("tumix-" + i);
			jdbc.update("insert into catalog.product_image (product_id, presentation_id, stored_file_id, sort_order) values (?, ?, ?, ?)",
					productId, presentationId, file, 6 - i);
			urls.add(storedFiles.publicUrl(file).orElseThrow());
		}
		// La de mayor orden se retira: no cuenta ni sale
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", presentations.get(0));

		// Orden del detalle (sort_order): REF-5, REF-4 (sin imagen), REF-3, REF-2. La imagen principal es la de REF-5
		// (la de menor orden), así que su miniatura no se repite.
		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].presentationCount", count -> count.assertThat().isEqualTo(4))
			.hasPathSatisfying("$.items[0].mainImageUrl", url -> url.assertThat().isEqualTo(urls.get(3)))
			.hasPathSatisfying("$.items[0].mainPresentationId",
					id -> id.assertThat().isEqualTo(presentations.get(4).toString()))
			.hasPathSatisfying("$.items[0].presentationImages[*].presentationId",
					ids -> ids.assertThat()
						.asList()
						.containsExactly(presentations.get(2).toString(), presentations.get(1).toString()))
			.hasPathSatisfying("$.items[0].presentationImages[0].url",
					url -> url.assertThat().isEqualTo(urls.get(2)));
	}

	@Test
	void aProductWithOnePresentationHasNoThumbnails() {
		UUID productId = product("Solo una " + tag, "solo-una");
		UUID presentationId = presentation(productId, "REF-A", "SOLA X6", 3, 1);
		jdbc.update("insert into catalog.product_image (product_id, presentation_id, stored_file_id, sort_order) values (?, ?, ?, 0)",
				productId, presentationId, upload("sola"));

		assertThat(mvc.get().uri(BASE + "/products?q={q}", tag).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].presentationImages", images -> images.assertThat().asList().isEmpty());
	}

	private UUID upload(String name) {
		byte[] webp = ("RIFF$\u0000\u0000\u0000WEBPVP8 " + name + tag).getBytes(StandardCharsets.ISO_8859_1);
		UUID fileId = fileService.upload(new Viewer(UUID.randomUUID(), Set.of("admin")), "catalog_image",
				name + ".webp", webp, InetAddress.ofLiteral("127.0.0.1")).file().fileId();
		storedFiles.attach(fileId, "catalog_image");
		return fileId;
	}

	@Test
	void availabilityNeedsASession() {
		UUID productId = product("Galletas de avena " + tag, "galletas-de-avena");
		UUID presentationId = presentation(productId, "REF-A", "GALL AVENA X6", 7, 1);

		assertThat(mvc.get().uri(BASE + "/presentations/{id}/availability", presentationId).exchange())
			.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void aBadTokenIsRejectedEvenOnPublicRoutes() {
		assertThat(mvc.get().uri(BASE + "/lines").header(HttpHeaders.AUTHORIZATION, "Bearer no-sirve").exchange())
			.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	/** Hallazgo F-06 de las pruebas de ruptura: un parámetro mal escrito decía que el cuerpo no era JSON. */
	@Test
	void aBadParameterSaysWhichOne() {
		assertThat(mvc.get().uri(BASE + "/products?size=abc").exchange()).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_parameter"))
			.hasPathSatisfying("$.detail", value -> value.assertThat().asString().contains("size"));
		assertThat(mvc.get().uri(BASE + "/products/no-es-uuid").exchange()).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_parameter"));
	}

}
