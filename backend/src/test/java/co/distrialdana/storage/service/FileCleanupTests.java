package co.distrialdana.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.storage.StoredFiles;
import co.distrialdana.storage.service.FileViews.Tagged;
import co.distrialdana.storage.service.FileViews.Viewer;

/** La limpieza nocturna: huérfanos, contenido vencido y que el registro se conserve (02-storage.dbml, retención). */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class FileCleanupTests {

	private static final InetAddress IP = InetAddress.ofLiteral("127.0.0.1");

	private final HttpClient http = HttpClient.newHttpClient();

	@Autowired
	private FileService files;

	@Autowired
	private FileCleanup cleanup;

	@Autowired
	private StoredFiles storedFiles;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private MutableClock clock;

	/** Como en S3, a quien no puede listar el bucket se le responde 403 por un archivo que ya no existe. */
	private static final int GONE = 403;

	private final Viewer admin = new Viewer(UUID.randomUUID(), Set.of("admin"));

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
	}

	private static byte[] webp(String text) {
		return ("RIFF$\u0000\u0000\u0000WEBPVP8 " + text).getBytes(StandardCharsets.ISO_8859_1);
	}

	private int status(String url) throws IOException, InterruptedException {
		return http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.discarding())
			.statusCode();
	}

	private Tagged image(String text) {
		return files.upload(admin, "catalog_image", text + ".webp", webp(text), IP);
	}

	private long logged(UUID fileId, String action) {
		return jdbc.queryForObject("""
				select count(*) from storage.file_change_log
				where stored_file_id = ? and action = cast(? as storage.file_change_action_enum) and changed_by is null
				""", Long.class, fileId, action);
	}

	@Test
	void anOrphanIsRetiredAfterADayButAnAttachedFileStays() throws Exception {
		Tagged orphan = image("huerfana");
		Tagged used = image("usada");
		storedFiles.attach(used.file().fileId(), "catalog_image");

		clock.advance(Duration.ofHours(23));
		cleanup.run();
		assertThat(status(orphan.file().publicUrl())).isEqualTo(200);

		clock.advance(Duration.ofHours(2));
		FileCleanup.Result result = cleanup.run();
		assertThat(result.ran()).isTrue();
		assertThat(result.orphans()).isPositive();

		assertThat(status(orphan.file().publicUrl())).isEqualTo(GONE);
		Tagged retired = files.get(orphan.file().fileId(), admin);
		assertThat(retired.file().removedAt()).isNotNull();
		assertThat(retired.file().currentVersion().contentAvailable()).isFalse();
		assertThat(logged(orphan.file().fileId(), "removed")).isEqualTo(1);
		assertThat(logged(orphan.file().fileId(), "content_purged")).isEqualTo(1);

		assertThat(status(used.file().publicUrl())).isEqualTo(200);
		assertThat(files.get(used.file().fileId(), admin).file().removedAt()).isNull();

		// Repetirla no hace nada nuevo
		cleanup.run();
		assertThat(logged(orphan.file().fileId(), "content_purged")).isEqualTo(1);
	}

	@Test
	void aReplacedImageLosesItsOldContentAfter45Days() throws Exception {
		Tagged first = image("vieja");
		storedFiles.attach(first.file().fileId(), "catalog_image");
		Tagged second = files.replace(admin, first.file().fileId(), webp("nueva"), first.tag(), IP);

		clock.advance(Duration.ofDays(44));
		cleanup.run();
		assertThat(status(first.file().publicUrl())).isEqualTo(200);

		clock.advance(Duration.ofDays(2));
		cleanup.run();
		assertThat(status(first.file().publicUrl())).isEqualTo(GONE);
		assertThat(status(second.file().publicUrl())).isEqualTo(200);
		assertThat(files.versions(first.file().fileId(), admin).items())
			.extracting(FileViews.FileVersionView::contentAvailable)
			.containsExactly(true, false);
	}

	@Test
	void aResumeIsGoneAfter90DaysAndARemovedImageAfter45() throws Exception {
		Viewer applicant = new Viewer(UUID.randomUUID(), Set.of("customer"));
		Tagged resume = files.upload(applicant, "resume", "hoja.pdf",
				"%PDF-1.7\n% hoja\n%%EOF".getBytes(StandardCharsets.US_ASCII), IP);
		storedFiles.attach(resume.file().fileId(), "resume");
		Tagged image = image("retirada");
		storedFiles.attach(image.file().fileId(), "catalog_image");
		storedFiles.remove(image.file().fileId(), admin.userId(), IP);

		clock.advance(Duration.ofDays(46));
		cleanup.run();
		assertThat(status(image.file().publicUrl())).isEqualTo(GONE);
		assertThat(files.downloadLink(resume.file().fileId(), applicant).url()).isNotNull();

		clock.advance(Duration.ofDays(45));
		cleanup.run();
		assertThatThrownBy(() -> files.downloadLink(resume.file().fileId(), applicant))
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getStatus().value()).isEqualTo(410));
		// El registro se conserva
		assertThat(files.get(resume.file().fileId(), applicant).file().originalName()).isEqualTo("hoja.pdf");
	}

	@Test
	void twoWorkersDoNotCleanAtTheSameTime() throws Exception {
		try (Connection other = dataSource.getConnection();
				PreparedStatement lock = other.prepareStatement("select pg_advisory_lock(?)")) {
			lock.setLong(1, FileCleanup.LOCK_KEY);
			lock.execute();
			assertThat(cleanup.run().ran()).isFalse();
			try (PreparedStatement unlock = other.prepareStatement("select pg_advisory_unlock(?)")) {
				unlock.setLong(1, FileCleanup.LOCK_KEY);
				unlock.execute();
			}
		}
		assertThat(cleanup.run().ran()).isTrue();
	}

}
