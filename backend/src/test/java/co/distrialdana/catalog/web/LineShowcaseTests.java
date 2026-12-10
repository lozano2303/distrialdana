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
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.storage.StoredFiles;
import co.distrialdana.storage.service.FileService;
import co.distrialdana.storage.service.FileViews.Viewer;

/**
 * E4 de 12-ux-ui/catalog-redesign.md: las imágenes de cada línea, turnándose entre aliados. Cada prueba esconde lo
 * que dejaron las demás y lo deshace al terminar (la transacción de la prueba, que MockMvc comparte), así el resultado
 * no depende del resto de la base.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.catalog.cache-ttl=0s" })
@AutoConfigureMockMvc
@Transactional
class LineShowcaseTests {

	private static final String BASE = "/api/v1/catalog";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@Autowired
	private FileService fileService;

	@Autowired
	private StoredFiles storedFiles;

	private String tag;

	private long segmentId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = "zs" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		// Solo la línea de aseo y sin los aliados de otras pruebas
		jdbc.update("update catalog.product_line set is_active = (code = 'cleaning')");
		jdbc.update("update catalog.partner set is_active = false");
		long categoryId = jdbc.queryForObject("""
				insert into catalog.category (product_line_id, name)
				values ((select product_line_id from catalog.product_line where code = 'cleaning'), ?) returning category_id
				""", Long.class, "Hogar " + tag);
		segmentId = jdbc.queryForObject(
				"insert into catalog.segment (category_id, name) values (?, ?) returning segment_id", Long.class,
				categoryId, "Detergentes " + tag);
	}

	@Test
	void eachLineTakesTurnsBetweenPartnersAndOnlyBringsVisibleProductsWithImage() throws Exception {
		long first = partner("Aliado A " + tag, 1);
		long second = partner("Aliado B " + tag, 2);
		for (int i = 1; i <= 5; i++) {
			product(first, "a" + i, true, true);
		}
		product(second, "b1", true, true);
		product(second, "b2", true, true);
		product(second, "sin-imagen", false, true);
		product(second, "inactivo", true, false);

		var result = mvc.get().uri(BASE + "/lines/showcase").exchange();
		assertThat(result).hasStatus(HttpStatus.OK);
		String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

		List<String> codes = JsonPath.read(body, "$.items[*].code");
		assertThat(codes).containsExactly("cleaning");
		List<String> partners = JsonPath.read(body, "$.items[0].items[*].partnerName");
		List<String> slugs = JsonPath.read(body, "$.items[0].items[*].slug");
		List<String> urls = JsonPath.read(body, "$.items[0].items[*].imageUrl");
		// Turnándose: uno de cada aliado mientras los dos tengan, y luego lo que le queda al primero
		assertThat(partners).containsExactly("Aliado A " + tag, "Aliado B " + tag, "Aliado A " + tag,
				"Aliado B " + tag, "Aliado A " + tag, "Aliado A " + tag, "Aliado A " + tag);
		assertThat(slugs).noneMatch(slug -> slug.startsWith("sin-imagen") || slug.startsWith("inactivo"));
		assertThat(urls).allMatch(url -> url != null && url.startsWith("http"));
	}

	@Test
	void aLineShowsAtMostEightImages() {
		long only = partner("Aliado Único " + tag, 1);
		for (int i = 1; i <= 10; i++) {
			product(only, "p" + i, true, true);
		}

		assertThat(mvc.get().uri(BASE + "/lines/showcase").exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].items", items -> items.assertThat().asList().hasSize(8));
	}

	private long partner(String name, int sortOrder) {
		long partnerId = jdbc.queryForObject("""
				insert into catalog.partner (product_line_id, name, sort_order)
				values ((select product_line_id from catalog.product_line where code = 'cleaning'), ?, ?)
				returning partner_id
				""", Long.class, name, sortOrder);
		return jdbc.queryForObject("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id",
				Long.class, partnerId, "Marca " + name);
	}

	/** Un producto de la marca, con una presentación activa; con imagen general si {@code image}. */
	private void product(long brandId, String slug, boolean image, boolean active) {
		UUID productId = jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug, is_active)
				values (?, ?, ?, ?, ?) returning product_id
				""", UUID.class, brandId, segmentId, "Producto " + slug + " " + tag, slug + "-" + tag, active);
		jdbc.update("""
				insert into catalog.presentation (product_id, reference, short_name, units_per_box)
				values (?, ?, ?, 12)
				""", productId, (slug + tag).substring(0, Math.min(30, slug.length() + tag.length())), slug);
		if (image) {
			jdbc.update("insert into catalog.product_image (product_id, stored_file_id, sort_order) values (?, ?, 0)",
					productId, upload(slug));
		}
	}

	private UUID upload(String name) {
		byte[] webp = ("RIFF$\u0000\u0000\u0000WEBPVP8 " + name + tag).getBytes(StandardCharsets.ISO_8859_1);
		UUID fileId = fileService.upload(new Viewer(UUID.randomUUID(), Set.of("admin")), "catalog_image",
				name + ".webp", webp, InetAddress.ofLiteral("127.0.0.1")).file().fileId();
		storedFiles.attach(fileId, "catalog_image");
		return fileId;
	}

}
