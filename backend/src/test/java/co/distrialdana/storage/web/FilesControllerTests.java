package co.distrialdana.storage.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.service.AccessTokens;
import co.distrialdana.storage.FileVersionCreated;
import co.distrialdana.storage.StoredFiles;

/** HU-STO-001: subir, reemplazar con versiones, quién ve qué y los cambios para el catálogo sin internet. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class FilesControllerTests {

	private static final String BASE = "/api/v1/files";

	private static final byte[] WEBP = "RIFF$\u0000\u0000\u0000WEBPVP8 imagen uno"
		.getBytes(StandardCharsets.ISO_8859_1);

	private static final byte[] WEBP_2 = "RIFF$\u0000\u0000\u0000WEBPVP8 imagen dos"
		.getBytes(StandardCharsets.ISO_8859_1);

	private static final byte[] PDF = "%PDF-1.7\n% hoja de vida de prueba\n%%EOF".getBytes(StandardCharsets.US_ASCII);

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13 };

	private final HttpClient http = HttpClient.newHttpClient();

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AccessTokens accessTokens;

	@Autowired
	private MutableClock clock;

	@Autowired
	private ApplicationEvents events;

	@Autowired
	private StoredFiles storedFiles;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + accessTokens.issue(userId, UUID.randomUUID(), List.of(roles), clock.instant());
	}

	private String admin() {
		return token(UUID.randomUUID(), "admin");
	}

	private MvcTestResult upload(String token, String category, String name, byte[] content) {
		return mvc.post()
			.uri(BASE + "/uploads")
			.header(HttpHeaders.AUTHORIZATION, token)
			.multipart()
			.file(new MockMultipartFile("file", name, "application/octet-stream", content))
			.param("category", category)
			.exchange();
	}

	private MvcTestResult replace(String token, String fileId, byte[] content, String ifMatch) {
		var request = mvc.post()
			.uri(BASE + "/" + fileId + "/versions")
			.header(HttpHeaders.AUTHORIZATION, token)
			.multipart()
			.file(new MockMultipartFile("file", "nueva.webp", "image/webp", content));
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	private static String id(MvcTestResult result) {
		return JsonPath.read(body(result), "$.fileId");
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private HttpResponse<byte[]> fetch(String url) throws IOException, InterruptedException {
		return http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
	}

	@Test
	void anImageIsPublicAndItsReplacementKeepsTheOldVersion() throws Exception {
		String admin = admin();
		MvcTestResult uploaded = upload(admin, "catalog_image", "galletas.webp", WEBP);
		assertThat(uploaded).hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.hasPathSatisfying("$.attached", value -> value.assertThat().isEqualTo(false))
			.hasPathSatisfying("$.currentVersion.mediaType", value -> value.assertThat().isEqualTo("image/webp"));
		String fileId = id(uploaded);
		String firstUrl = JsonPath.read(body(uploaded), "$.publicUrl");

		// Se ve sin sesión, desde el bucket público
		HttpResponse<byte[]> image = fetch(firstUrl);
		assertThat(image.statusCode()).isEqualTo(200);
		assertThat(image.body()).isEqualTo(WEBP);
		assertThat(image.headers().firstValue("Cache-Control")).hasValue("public, max-age=31536000, immutable");

		// CA1: reemplazar pide la versión que se leyó
		String tag = uploaded.getResponse().getHeader(HttpHeaders.ETAG);
		assertThat(replace(admin, fileId, WEBP_2, null)).hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(replace(admin, fileId, WEBP_2, "\"99\"")).hasStatus(HttpStatus.PRECONDITION_FAILED);
		MvcTestResult replaced = replace(admin, fileId, WEBP_2, tag);
		assertThat(replaced).hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.hasPathSatisfying("$.currentVersion.versionNumber", value -> value.assertThat().isEqualTo(2));
		String secondUrl = JsonPath.read(body(replaced), "$.publicUrl");
		assertThat(secondUrl).isNotEqualTo(firstUrl);
		assertThat(fetch(secondUrl).body()).isEqualTo(WEBP_2);
		assertThat(fetch(firstUrl).statusCode()).isEqualTo(200);

		assertThat(mvc.get().uri(BASE + "/" + fileId + "/versions").header(HttpHeaders.AUTHORIZATION, admin).exchange())
			.bodyJson()
			.hasPathSatisfying("$.items[*].versionNumber", value -> value.assertThat().asList().containsExactly(2, 1));
		assertThat(events.stream(FileVersionCreated.class).filter(event -> event.fileId().toString().equals(fileId)))
			.extracting(FileVersionCreated::versionNumber)
			.containsExactly(1, 2);
	}

	@Test
	void theTypeAndSizeComeFromTheCategory() {
		String admin = admin();
		// Un PNG con nombre .webp no pasa: se mira el contenido
		assertThat(upload(admin, "catalog_image", "falsa.webp", PNG)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("unsupported_file_type"));
		assertThat(upload(admin, "catalog_image", "vacia.webp", new byte[0]))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		byte[] big = Arrays.copyOf(WEBP, 2 * 1024 * 1024 + 1);
		assertThat(upload(admin, "catalog_image", "grande.webp", big)).hasStatus(HttpStatus.CONTENT_TOO_LARGE)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("file_too_large"));
		// El reporte del ERP espera Q-035
		assertThat(upload(admin, "erp_report", "reporte.pdf", PDF)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(upload(admin, "otra_cosa", "x.pdf", PDF)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("unknown_category"));
		assertThat(upload(admin, "purchase_order_document", "orden.pdf", PDF)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void aResumeIsOnlyForItsOwnerAndHumanResources() throws Exception {
		UUID owner = UUID.randomUUID();
		String ownerToken = token(owner, "customer");
		assertThat(upload(ownerToken, "catalog_image", "x.webp", WEBP)).hasStatus(HttpStatus.FORBIDDEN);
		MvcTestResult uploaded = upload(ownerToken, "resume", "hoja de vida.pdf", PDF);
		assertThat(uploaded).hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.hasPathSatisfying("$.publicUrl", value -> value.assertThat().isNull());
		String fileId = id(uploaded);

		// Para otro cliente no existe; recursos humanos sí la ve
		String stranger = token(UUID.randomUUID(), "customer");
		assertThat(mvc.get().uri(BASE + "/" + fileId).header(HttpHeaders.AUTHORIZATION, stranger).exchange())
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.post().uri(BASE + "/" + fileId + "/download-link").header(HttpHeaders.AUTHORIZATION, stranger)
			.exchange()).hasStatus(HttpStatus.NOT_FOUND);
		String hr = token(UUID.randomUUID(), "human_resources");
		assertThat(mvc.get().uri(BASE + "/" + fileId).header(HttpHeaders.AUTHORIZATION, hr).exchange())
			.hasStatus(HttpStatus.OK);

		MvcTestResult link = mvc.post()
			.uri(BASE + "/" + fileId + "/download-link")
			.header(HttpHeaders.AUTHORIZATION, hr)
			.exchange();
		assertThat(link).hasStatus(HttpStatus.OK);
		HttpResponse<byte[]> download = fetch(JsonPath.read(body(link), "$.url"));
		assertThat(download.statusCode()).isEqualTo(200);
		assertThat(download.body()).isEqualTo(PDF);
		assertThat(download.headers().firstValue("Content-Disposition")).get().asString().contains("hoja de vida.pdf");

		// El bucket privado no se abre sin firma
		String unsigned = JsonPath.<String>read(body(link), "$.url").replaceAll("\\?.*", "");
		assertThat(fetch(unsigned).statusCode()).isEqualTo(403);
		assertThat(mvc.get().uri(BASE + "/" + fileId + "/versions").header(HttpHeaders.AUTHORIZATION, hr).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void theFieldAppGetsOnlyWhatChanged() {
		String admin = admin();
		Instant since = clock.instant();
		String first = id(upload(admin, "catalog_image", "uno.webp", WEBP));
		clock.advance(java.time.Duration.ofSeconds(1));
		String second = id(upload(admin, "catalog_image", "dos.webp", WEBP_2));
		upload(token(UUID.randomUUID(), "customer"), "resume", "privada.pdf", PDF);

		// CA3: de a uno, con cursor, y sin los documentos privados
		String advisor = token(UUID.randomUUID(), "sales_advisor");
		MvcTestResult page = mvc.get()
			.uri(BASE + "/changes")
			.param("since", since.toString())
			.param("limit", "1")
			.header(HttpHeaders.AUTHORIZATION, advisor)
			.exchange();
		assertThat(page).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items[0].fileId", value -> value.assertThat().isEqualTo(first))
			.hasPathSatisfying("$.items[0].action", value -> value.assertThat().isEqualTo("created"));
		String cursor = JsonPath.read(body(page), "$.nextCursor");
		MvcTestResult rest = mvc.get()
			.uri(BASE + "/changes")
			.param("since", since.toString())
			.param("after", cursor)
			.header(HttpHeaders.AUTHORIZATION, advisor)
			.exchange();
		assertThat(rest).bodyJson()
			.hasPathSatisfying("$.items[*].fileId", value -> value.assertThat().asList().containsExactly(second))
			.hasPathSatisfying("$.nextCursor", value -> value.assertThat().isNull());

		// El catálogo lo usa y luego lo retira: el retiro también llega
		assertThatThrownBy(() -> storedFiles.attach(UUID.fromString(second), "resume"))
			.isInstanceOf(ApiException.class);
		storedFiles.attach(UUID.fromString(second), "catalog_image");
		assertThat(storedFiles.publicUrl(UUID.fromString(second))).get().asString().contains("/catalog_image/");
		storedFiles.remove(UUID.fromString(second), UUID.randomUUID(), InetAddress.ofLiteral("127.0.0.1"));
		assertThat(mvc.get()
			.uri(BASE + "/changes")
			.param("since", since.toString())
			.param("after", cursor)
			.header(HttpHeaders.AUTHORIZATION, advisor)
			.exchange()).bodyJson()
			.hasPathSatisfying("$.items[*].action", value -> value.assertThat().asList().containsExactly("created", "removed"));

		assertThat(mvc.get()
			.uri(BASE + "/changes")
			.param("since", since.toString())
			.header(HttpHeaders.AUTHORIZATION, token(UUID.randomUUID(), "customer"))
			.exchange()).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get()
			.uri(BASE + "/changes")
			.param("since", since.toString())
			.param("after", "no-es-un-cursor")
			.header(HttpHeaders.AUTHORIZATION, advisor)
			.exchange()).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(BASE + "/" + second).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

}
