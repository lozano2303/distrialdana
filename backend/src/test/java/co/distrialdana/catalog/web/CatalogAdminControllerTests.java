package co.distrialdana.catalog.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.catalog.ProductDeactivated;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.storage.service.FileService;
import co.distrialdana.storage.service.FileViews.Viewer;

/**
 * El panel del catálogo: solo el administrador crea y cambia la clasificación, los aliados, las marcas, los productos,
 * sus presentaciones e imágenes; nada se borra, todo queda en la auditoría y el producto protege sus cambios con
 * If-Match.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class CatalogAdminControllerTests {

	private static final String BASE = "/api/v1/catalog";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@Autowired
	private ApplicationEvents events;

	@Autowired
	private FileService fileService;

	private UUID adminId;

	/** Texto único de cada prueba, para no chocar con las demás. */
	private String tag;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = "zk" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		adminId = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.INTERNAL, "catalogo-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(String... roles) {
		return "Bearer " + testSessions.issue(adminId, List.of(roles), clock.instant());
	}

	private MvcTestResult send(String method, String path, String json, String ifMatch, String... roles) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(BASE + path);
			case "PATCH" -> mvc.patch().uri(BASE + path);
			default -> mvc.delete().uri(BASE + path);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, token(roles.length == 0 ? new String[] { "admin" } : roles));
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private long createdId(MvcTestResult result, String path) {
		assertThat(result).hasStatus(HttpStatus.CREATED);
		return ((Number) JsonPath.read(body(result), path)).longValue();
	}

	private int line(String code) {
		return jdbc.queryForObject("select product_line_id from catalog.product_line where code = ?", Integer.class,
				code);
	}

	private long audited(String action, String entityId) {
		return jdbc.queryForObject("""
				select count(*) from security.audit_log
				where module = 'catalog' and action = ? and entity_id = ? and app_user_id = ?
				""", Long.class, action, entityId, adminId);
	}

	/** Una categoría, un segmento, un aliado y una marca nuevos: lo mínimo para crear un producto. */
	private record Base(long categoryId, long segmentId, long partnerId, long brandId) {
	}

	private Base base() {
		long categoryId = createdId(send("POST", "/categories",
				"{\"lineId\": %d, \"name\": \"Galletería %s\"}".formatted(line("confectionery"), tag), null),
				"$.categoryId");
		long segmentId = createdId(send("POST", "/categories/" + categoryId + "/segments",
				"{\"name\": \"Galletas dulces %s\"}".formatted(tag), null), "$.segmentId");
		long partnerId = createdId(send("POST", "/partners",
				"{\"name\": \"Aliado %s\", \"lineId\": %d, \"code\": \"%s\"}".formatted(tag, line("confectionery"), tag),
				null), "$.partnerId");
		long brandId = createdId(send("POST", "/partners/" + partnerId + "/brands",
				"{\"name\": \"Marca %s\"}".formatted(tag), null), "$.brandId");
		return new Base(categoryId, segmentId, partnerId, brandId);
	}

	private MvcTestResult createProduct(Base base, String slug) {
		return send("POST", "/products", """
				{"brandId": %d, "segmentId": %d, "commercialName": "Galletas de avena %s", "slug": "%s"}
				""".formatted(base.brandId(), base.segmentId(), tag, slug), null);
	}

	private UUID productId(MvcTestResult created) {
		return UUID.fromString(JsonPath.read(body(created), "$.productId"));
	}

	private MvcTestResult addPresentation(UUID productId, String reference, String ifMatch) {
		return send("POST", "/products/" + productId + "/presentations", """
				{"reference": "%s", "shortName": "GALL AVENA X6", "packaging": "Paquete de 6", "unitsPerBox": 24}
				""".formatted(reference), ifMatch);
	}

	private String ref(String suffix) {
		return (tag + suffix).substring(0, Math.min(30, tag.length() + suffix.length()));
	}

	@Test
	void onlyTheAdminChangesTheCatalog() {
		assertThat(send("POST", "/categories", "{\"lineId\": 1, \"name\": \"x\"}", null, "sales_advisor"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.post().uri(BASE + "/partners").contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\": \"x\", \"lineId\": 1}").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri(BASE + "/products?includeInactive=true").exchange())
			.hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri(BASE + "/partners?includeInactive=true")
			.header(HttpHeaders.AUTHORIZATION, token("customer"))
			.exchange()).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void theClassificationIsManagedAndAnInactiveCategoryLeavesThePublicCatalog() {
		Base base = base();
		assertThat(send("POST", "/categories",
				"{\"lineId\": %d, \"name\": \"GALLETERÍA %s\"}".formatted(line("confectionery"), tag), null))
			.hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.code", code -> code.assertThat().isEqualTo("category_name_taken"));
		assertThat(send("POST", "/categories", "{\"lineId\": 999, \"name\": \"Otra " + tag + "\"}", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);

		assertThat(send("PATCH", "/segments/" + base.segmentId(), "{\"name\": \"Galletas de mantequilla " + tag + "\"}",
				null)).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.name", name -> name.assertThat().isEqualTo("Galletas de mantequilla " + tag));
		assertThat(send("PATCH", "/categories/" + base.categoryId(), "{\"isActive\": false}", null))
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.isActive", active -> active.assertThat().isEqualTo(false));
		assertThat(send("PATCH", "/categories/" + base.categoryId(), "{}", null)).hasStatus(HttpStatus.BAD_REQUEST);

		assertThat(mvc.get().uri(BASE + "/lines").exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].categories[?(@.categoryId == " + base.categoryId() + ")]",
					found -> found.assertThat().asList().isEmpty());
		assertThat(mvc.get().uri(BASE + "/lines?includeInactive=true").header(HttpHeaders.AUTHORIZATION, token("admin"))
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].categories[?(@.categoryId == " + base.categoryId() + ")].isActive",
					found -> found.assertThat().asList().containsExactly(false));
		assertThat(audited("category.update", Long.toString(base.categoryId()))).isEqualTo(1);
		assertThat(audited("segment.update", Long.toString(base.segmentId()))).isEqualTo(1);
	}

	/** Las líneas y los aliados del público salen de una caché: cada cambio del panel la vacía. */
	@Test
	void theAdminChangesReachThePublicListsRightAway() {
		Base base = base();
		String lines = BASE + "/lines";
		String partners = BASE + "/partners?lineId=" + line("confectionery");
		assertThat(mvc.get().uri(lines).exchange()).bodyJson()
			.hasPathSatisfying("$.items[*].categories[?(@.categoryId == " + base.categoryId() + ")].name",
					names -> names.assertThat().asList().containsExactly("Galletería " + tag));
		assertThat(mvc.get().uri(partners).exchange()).bodyJson()
			.hasPathSatisfying("$.items[?(@.partnerId == " + base.partnerId() + ")].name",
					names -> names.assertThat().asList().containsExactly("Aliado " + tag));

		assertThat(send("PATCH", "/categories/" + base.categoryId(), "{\"name\": \"Bizcochería " + tag + "\"}", null))
			.hasStatus(HttpStatus.OK);
		assertThat(send("PATCH", "/partners/" + base.partnerId(), "{\"name\": \"Aliado Kiwi " + tag + "\"}", null))
			.hasStatus(HttpStatus.OK);

		assertThat(mvc.get().uri(lines).exchange()).bodyJson()
			.hasPathSatisfying("$.items[*].categories[?(@.categoryId == " + base.categoryId() + ")].name",
					names -> names.assertThat().asList().containsExactly("Bizcochería " + tag));
		assertThat(mvc.get().uri(partners).exchange()).bodyJson()
			.hasPathSatisfying("$.items[?(@.partnerId == " + base.partnerId() + ")].name",
					names -> names.assertThat().asList().containsExactly("Aliado Kiwi " + tag));
	}

	@Test
	void partnersAndBrandsAreEditedAndTheirNamesDoNotRepeat() {
		Base base = base();
		assertThat(send("POST", "/partners",
				"{\"name\": \"ALIADO %s\", \"lineId\": %d}".formatted(tag, line("food")), null))
			.hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.code", code -> code.assertThat().isEqualTo("partner_name_taken"));
		assertThat(send("POST", "/partners/" + base.partnerId() + "/brands", "{\"name\": \"marca " + tag + "\"}",
				null)).hasStatus(HttpStatus.CONFLICT);

		assertThat(send("PATCH", "/partners/" + base.partnerId(),
				"{\"name\": \"Aliado Nuevo %s\", \"lineId\": %d}".formatted(tag, line("food")), null))
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.lineId", lineId -> lineId.assertThat().isEqualTo(line("food")));
		assertThat(send("PATCH", "/brands/" + base.brandId(), "{\"isActive\": false}", null)).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.isActive", active -> active.assertThat().isEqualTo(false));
		assertThat(send("PATCH", "/brands/999999999", "{\"isActive\": false}", null)).hasStatus(HttpStatus.NOT_FOUND);

		assertThat(mvc.get().uri(BASE + "/partners?lineId=" + line("food")).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[?(@.partnerId == " + base.partnerId() + ")].brands[*]",
					brands -> brands.assertThat().asList().isEmpty());
		assertThat(audited("partner.update", Long.toString(base.partnerId()))).isEqualTo(1);
		assertThat(audited("brand.update", Long.toString(base.brandId()))).isEqualTo(1);
	}

	@Test
	void aPartnerHasAShortDescriptionThatIsAuditedAndCanBeRemoved() {
		Base base = base();
		assertThat(send("PATCH", "/partners/" + base.partnerId(),
				"{\"description\": \"  Dulces y gomitas para tiendas.  \"}", null)).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.description", d -> d.assertThat().isEqualTo("Dulces y gomitas para tiendas."));
		assertThat(mvc.get().uri(BASE + "/partners?lineId=" + line("confectionery")).exchange())
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[?(@.partnerId == " + base.partnerId() + ")].description",
					d -> d.assertThat().asList().containsExactly("Dulces y gomitas para tiendas."));
		assertThat(send("PATCH", "/partners/" + base.partnerId(), "{\"description\": \"%s\"}".formatted("x".repeat(201)),
				null)).hasStatus(HttpStatus.BAD_REQUEST);

		assertThat(send("PATCH", "/partners/" + base.partnerId(), "{\"description\": null}", null))
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.description", d -> d.assertThat().isNull());
		assertThat(audited("partner.update", Long.toString(base.partnerId()))).isEqualTo(2);
	}

	@Test
	void aNewProductShowsUpOnceItHasAPresentationAndStaysSoldOutUntilTheErp() {
		Base base = base();
		MvcTestResult created = createProduct(base, "galletas-" + tag);
		assertThat(created).hasStatus(HttpStatus.CREATED).hasHeader(HttpHeaders.ETAG, "\"0\"");
		UUID productId = productId(created);
		assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith("/products/" + productId);
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.NOT_FOUND);

		assertThat(createProduct(base, "galletas-" + tag)).hasStatus(HttpStatus.CONFLICT);
		assertThat(addPresentation(productId, ref("a"), null)).hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(addPresentation(productId, ref("a"), "\"7\"")).hasStatus(HttpStatus.PRECONDITION_FAILED);
		MvcTestResult presentation = addPresentation(productId, ref("a"), "\"0\"");
		assertThat(presentation).hasStatus(HttpStatus.CREATED).hasHeader(HttpHeaders.ETAG, "\"1\"");
		assertThat(addPresentation(productId, ref("a"), "\"1\"")).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.code", code -> code.assertThat().isEqualTo("presentation_reference_taken"));

		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.ETAG, "\"1\"")
			.bodyJson()
			.hasPathSatisfying("$.presentations[0].soldOut", soldOut -> soldOut.assertThat().isEqualTo(true));
		assertThat(audited("product.create", productId.toString())).isEqualTo(1);
	}

	@Test
	void editingAProductOnlyChangesWhatCameAndProtectsTheVersion() {
		Base base = base();
		UUID productId = productId(createProduct(base, "galletas-" + tag));
		addPresentation(productId, ref("a"), "\"0\"");

		assertThat(send("PATCH", "/products/" + productId, "{\"description\": \"Horneadas\"}", null))
			.hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(send("PATCH", "/products/" + productId, "{\"slug\": \"No Vale\"}", "\"1\""))
			.hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult updated = send("PATCH", "/products/" + productId,
				"{\"commercialName\": null, \"description\": \"Horneadas\"}", "\"1\"");
		assertThat(updated).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.ETAG, "\"2\"")
			.bodyJson()
			.hasPathSatisfying("$.name", name -> name.assertThat().isEqualTo("GALL AVENA X6"))
			.hasPathSatisfying("$.commercialName", name -> name.assertThat().isNull())
			.hasPathSatisfying("$.slug", slug -> slug.assertThat().isEqualTo("galletas-" + tag))
			.hasPathSatisfying("$.description", text -> text.assertThat().isEqualTo("Horneadas"));
		assertThat(send("PATCH", "/products/" + productId, "{\"description\": \"Otra\"}", "\"1\""))
			.hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(audited("product.update", productId.toString())).isEqualTo(1);
	}

	@Test
	void aDeactivatedProductLeavesTheCatalogAndComesBackWhenActivated() {
		Base base = base();
		UUID productId = productId(createProduct(base, "galletas-" + tag));
		addPresentation(productId, ref("a"), "\"0\"");

		assertThat(send("POST", "/products/" + productId + "/deactivate", null, "\"1\""))
			.hasStatus(HttpStatus.NO_CONTENT)
			.hasHeader(HttpHeaders.ETAG, "\"2\"");
		assertThat(events.stream(ProductDeactivated.class).filter(e -> e.productId().equals(productId)))
			.containsExactly(new ProductDeactivated(productId, adminId));
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get()
			.uri(BASE + "/products?q={q}&includeInactive=true", tag)
			.header(HttpHeaders.AUTHORIZATION, token("admin"))
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[*].isActive", active -> active.assertThat().asList().containsExactly(false));

		assertThat(send("POST", "/products/" + productId + "/deactivate", null, "\"2\""))
			.hasStatus(HttpStatus.NO_CONTENT)
			.hasHeader(HttpHeaders.ETAG, "\"2\"");
		assertThat(send("POST", "/products/" + productId + "/activate", null, "\"2\""))
			.hasStatus(HttpStatus.NO_CONTENT)
			.hasHeader(HttpHeaders.ETAG, "\"3\"");
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.OK);
		assertThat(audited("product.deactivate", productId.toString())).isEqualTo(1);
		assertThat(audited("product.activate", productId.toString())).isEqualTo(1);
	}

	@Test
	void anInactivePresentationIsOnlySeenByTheAdmin() {
		Base base = base();
		UUID productId = productId(createProduct(base, "galletas-" + tag));
		String first = JsonPath.read(body(addPresentation(productId, ref("a"), "\"0\"")), "$.presentationId");
		addPresentation(productId, ref("b"), "\"1\"");

		assertThat(send("PATCH", "/presentations/" + first, "{\"isActive\": false, \"packaging\": null}", "\"2\""))
			.hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.ETAG, "\"3\"")
			.bodyJson()
			.hasPathSatisfying("$.packaging", packaging -> packaging.assertThat().isNull())
			.hasPathSatisfying("$.isActive", active -> active.assertThat().isEqualTo(false));
		assertThat(send("PATCH", "/presentations/" + first, "{\"unitsPerBox\": 0}", "\"3\""))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send("PATCH", "/presentations/" + UUID.randomUUID(), "{\"isActive\": true}", "\"3\""))
			.hasStatus(HttpStatus.NOT_FOUND);

		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.presentations[*].reference",
					refs -> refs.assertThat().asList().containsExactly(ref("b")));
		assertThat(mvc.get()
			.uri(BASE + "/products/{id}?includeInactive=true", productId)
			.header(HttpHeaders.AUTHORIZATION, token("admin"))
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.presentations[*].reference",
					refs -> refs.assertThat().asList().containsExactly(ref("a"), ref("b")));
		assertThat(audited("presentation.update", first)).isEqualTo(1);
	}

	@Test
	void imagesAreAddedToTheProductAndRemovedWithoutLosingTheRecord() {
		Base base = base();
		UUID productId = productId(createProduct(base, "galletas-" + tag));
		addPresentation(productId, ref("a"), "\"0\"");
		UUID other = productId(createProduct(base, "otro-" + tag));
		String otherPresentation = JsonPath.read(body(addPresentation(other, ref("o"), "\"0\"")), "$.presentationId");
		UUID fileId = upload("principal");

		assertThat(send("POST", "/products/" + productId + "/images",
				"{\"fileId\": \"%s\", \"presentationId\": \"%s\"}".formatted(fileId, otherPresentation), null))
			.hasStatus(HttpStatus.UNPROCESSABLE_ENTITY)
			.bodyJson()
			.hasPathSatisfying("$.code", code -> code.assertThat().isEqualTo("presentation_not_in_product"));
		long imageId = createdId(send("POST", "/products/" + productId + "/images",
				"{\"fileId\": \"%s\"}".formatted(fileId), null), "$.imageId");
		assertThat(send("POST", "/products/" + other + "/images", "{\"fileId\": \"%s\"}".formatted(fileId), null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.images[*].imageId", ids -> ids.assertThat().asList().containsExactly((int) imageId));

		assertThat(send("DELETE", "/products/" + productId + "/images/" + imageId, null, null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("DELETE", "/products/" + productId + "/images/" + imageId, null, null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("DELETE", "/products/" + other + "/images/" + imageId, null, null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri(BASE + "/products/{id}", productId).exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.images", images -> images.assertThat().asList().isEmpty());
		assertThat(jdbc.queryForObject(
				"select removed_at is not null from catalog.product_image where product_image_id = ?", Boolean.class,
				imageId)).isTrue();
		assertThat(jdbc.queryForObject(
				"select removed_at is not null from storage.stored_file where stored_file_id = ?", Boolean.class,
				fileId)).isTrue();
		assertThat(audited("product_image.remove", Long.toString(imageId))).isEqualTo(1);
	}

	@Test
	void aPartnerLogoIsReplacedAndTheOldFileRetired() {
		UUID first = upload("logo1");
		UUID second = upload("logo2");
		long partnerId = createdId(send("POST", "/partners", "{\"name\": \"Aliado %s\", \"lineId\": %d, \"logoFileId\": \"%s\"}"
			.formatted(tag, line("cleaning"), first), null), "$.partnerId");

		assertThat(send("PATCH", "/partners/" + partnerId, "{\"logoFileId\": \"%s\"}".formatted(second), null))
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.logoFileId", logo -> logo.assertThat().isEqualTo(second.toString()))
			.hasPathSatisfying("$.logoUrl", url -> url.assertThat().isNotNull());
		assertThat(jdbc.queryForObject(
				"select removed_at is not null from storage.stored_file where stored_file_id = ?", Boolean.class,
				first)).isTrue();
		assertThat(send("PATCH", "/partners/" + partnerId, "{\"logoFileId\": null}", null)).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.logoUrl", url -> url.assertThat().isNull());
	}

	private UUID upload(String name) {
		byte[] webp = ("RIFF$\u0000\u0000\u0000WEBPVP8 " + name + tag).getBytes(StandardCharsets.ISO_8859_1);
		return fileService.upload(new Viewer(adminId, Set.of("admin")), "catalog_image", name + ".webp", webp,
				InetAddress.ofLiteral("127.0.0.1")).file().fileId();
	}

}
