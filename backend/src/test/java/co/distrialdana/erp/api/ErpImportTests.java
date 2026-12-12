package co.distrialdana.erp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.erp.application.ImportProcessing;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-ERP-001: el administrador sube el maestro de clientes del ERP y la plataforma lo carga (06-data/erp-reports.md).
 * Los Excel se arman aquí con datos ficticios y las mismas columnas del ERP: ningún archivo real entra al repositorio.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class ErpImportTests {

	private static final String IMPORTS = "/api/v1/erp/imports";

	private static final java.time.ZoneId BOGOTA = java.time.ZoneId.of("America/Bogota");

	private static final List<String> HEADERS = List.of("Razón Social", "Zona", "Identificación", "Código",
			"Asesor Principal", "Nombre Común", "Estado", "Dirección", "Teléfono", "Contacto", "Canal", "Barrio",
			"Ciudad", "Departamento", "Agencia", "Latitud", "Longitud");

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
	private JsonMapper json;

	@Autowired
	private ImportProcessing processing;

	private UUID adminUser;

	private String admin;

	private String tag;

	private String agencyName;

	private int agencyId;

	private String city;

	private String department;

	private int municipalityId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		adminUser = user();
		admin = token(adminUser, "admin");
		tag = UUID.randomUUID().toString().substring(0, 8);
		agencyName = "Agencia Ficticia " + tag;
		agencyId = jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id) values (?, (select min(municipality_id)
				from locations.municipality)) returning agency_id""", Integer.class, agencyName);
		Map<String, Object> place = jdbc.queryForMap("""
				select m.municipality_id, m.name as city, d.name as department from locations.municipality m
				join locations.department d using (department_id) order by m.municipality_id limit 1""");
		municipalityId = ((Number) place.get("municipality_id")).intValue();
		city = (String) place.get("city");
		department = (String) place.get("department");
	}

	// ----- Apoyo -----

	private UUID user() {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"erp-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + testSessions.issue(userId, List.of(roles), clock.instant());
	}

	/** Una fila del maestro con datos ficticios; el código se puede pasar como número, como lo guarda el ERP. */
	private List<Object> row(Object code, String name, String status, Object latitude, Object longitude) {
		return new ArrayList<>(Arrays.asList("Inversiones Inventadas SAS", "Z01", "900123456", code,
				"Asesor de Prueba", name, status, "Carrera Ficticia 10 # 20-30", "3001234567", "Persona Inventada",
				"Canal " + tag, "Barrio Ficticio", city.toUpperCase(), department.toUpperCase(),
				agencyName.toUpperCase(), latitude, longitude));
	}

	private static byte[] excel(List<String> headers, List<List<Object>> rows) {
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Workbook workbook = new Workbook(out, "Pruebas", "1.0");
			Worksheet sheet = workbook.newWorksheet("Maestra clientes");
			for (int c = 0; c < headers.size(); c++) {
				sheet.value(0, c, headers.get(c));
			}
			for (int r = 0; r < rows.size(); r++) {
				List<Object> row = rows.get(r);
				for (int c = 0; c < row.size(); c++) {
					Object value = row.get(c);
					if (value instanceof Number number) {
						sheet.value(r + 1, c, number);
					}
					else if (value != null) {
						sheet.value(r + 1, c, value.toString());
					}
				}
			}
			workbook.finish();
			return out.toByteArray();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private String upload(byte[] content) {
		MvcTestResult result = mvc.post()
			.uri("/api/v1/files/uploads")
			.header(HttpHeaders.AUTHORIZATION, admin)
			.multipart()
			.file(new MockMultipartFile("file", "Maestra clientes " + tag + ".xlsx", "application/octet-stream",
					content))
			.param("category", "erp_report")
			.exchange();
		assertThat(result).hasStatus(HttpStatus.CREATED);
		return read(result).get("fileId").asString();
	}

	private MvcTestResult start(String token, String body) {
		return mvc.post()
			.uri(IMPORTS)
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	/** Sube el archivo, crea la importación y la procesa como el worker. */
	private String importFile(byte[] content) {
		MvcTestResult started = start(admin,
				"{\"reportType\": \"customers_master\", \"fileId\": \"" + upload(content) + "\"}");
		assertThat(started).hasStatus(HttpStatus.ACCEPTED);
		JsonNode received = read(started);
		assertThat(received.get("status").asString()).isEqualTo("received");
		String id = received.get("importId").asString();
		assertThat(started.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith(IMPORTS + "/" + id);
		while (processing.runNext()) {
			// Procesa todas las que estén en espera, como el worker
		}
		return id;
	}

	private JsonNode get(String uri) {
		MvcTestResult result = mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, admin).exchange();
		assertThat(result).hasStatusOk();
		return read(result);
	}

	private JsonNode read(MvcTestResult result) {
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private static String text(MvcTestResult result) {
		return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
	}

	private Map<String, Object> customer(String erpCode) {
		return jdbc.queryForMap("""
				select c.*, s.name as channel_name from customers.customer c
				left join customers.sales_channel s using (sales_channel_id) where c.erp_code = ?""", erpCode);
	}

	// ----- Pruebas -----

	@Test
	void theCustomersMasterCreatesAndUpdatesCustomers() {
		String code = "E-" + tag;
		String id = importFile(excel(HEADERS, List.of(row(code, "Tienda La Inventada", "Activo", 2.9273, -75.2819),
				row(code + "-2", "Sin Ubicación", "Inactivo", 0, 0), row("", "Sin código", "Activo", 2.9, -75.2))));

		JsonNode result = get(IMPORTS + "/" + id);
		assertThat(result.get("status").asString()).isEqualTo("completed_with_issues");
		assertThat(result.get("reportType").asString()).isEqualTo("customers_master");
		assertThat(result.get("fileName").asString()).isEqualTo("Maestra clientes " + tag + ".xlsx");
		assertThat(result.get("rowsRead").asInt()).isEqualTo(3);
		assertThat(result.get("rowsLoaded").asInt()).isEqualTo(2);
		assertThat(result.get("rowsWithErrors").asInt()).isEqualTo(1);
		assertThat(result.get("cutoffDate").asString()).isEqualTo(LocalDate.now(BOGOTA).toString());
		assertThat(result.get("finishedAt").isNull()).isFalse();

		Map<String, Object> created = customer(code);
		assertThat(created.get("business_name")).isEqualTo("Tienda La Inventada");
		assertThat(created.get("tax_id")).isEqualTo("900123456");
		assertThat(((Number) created.get("agency_id")).intValue()).isEqualTo(agencyId);
		assertThat(((Number) created.get("municipality_id")).intValue()).isEqualTo(municipalityId);
		assertThat(created.get("address")).isEqualTo("Carrera Ficticia 10 # 20-30");
		assertThat(created.get("zone")).isEqualTo("Barrio Ficticio");
		assertThat((BigDecimal) created.get("latitude")).isEqualByComparingTo("2.9273");
		assertThat(created.get("channel_name")).isEqualTo("Canal " + tag);
		assertThat(created.get("is_active")).isEqualTo(true);
		assertThat(created.get("synced_at")).isNotNull();
		// El teléfono y el contacto del ERP no se guardan
		assertThat(created.get("phone")).isNull();
		Map<String, Object> inactive = customer(code + "-2");
		assertThat(inactive.get("is_active")).isEqualTo(false);
		assertThat(inactive.get("deactivated_at")).isNotNull();
		assertThat(inactive.get("latitude")).isNull();

		JsonNode issues = get(IMPORTS + "/" + id + "/issues");
		List<String> lines = issues.get("items").valueStream()
			.map(issue -> issue.get("rowNumber").asString() + " " + issue.get("severity").asString() + " "
					+ issue.get("field").asString())
			.toList();
		assertThat(lines).contains("3 warning Latitud", "4 error Código");
		JsonNode errorsOnly = get(IMPORTS + "/" + id + "/issues?severity=error");
		assertThat(errorsOnly.get("items")).hasSize(1);

		// El mismo cliente en otro reporte: se actualiza, no se repite, y el número del ERP llega sin ".0"
		String numeric = "9" + Math.abs(tag.hashCode() % 1_000_000);
		importFile(excel(HEADERS, List.of(row(code, "Tienda La Inventada Dos", "Inactivo", 2.9273, -75.2819),
				row(Long.parseLong(numeric), "Con código numérico", "Activo", 2.9, -75.2))));
		assertThat(customer(code).get("business_name")).isEqualTo("Tienda La Inventada Dos");
		assertThat(customer(code).get("is_active")).isEqualTo(false);
		assertThat(jdbc.queryForObject("select count(*) from customers.customer where erp_code = ?", Integer.class,
				numeric)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from customers.sales_channel where name = ?", Integer.class,
				"Canal " + tag)).isEqualTo(1);
	}

	@Test
	void whatTheCustomerRegisteredIsNotOverwritten() {
		String code = "R-" + tag;
		importFile(excel(HEADERS, List.of(row(code, "Negocio Registrado", "Activo", 2.9273, -75.2819))));
		UUID customerId = (UUID) customer(code).get("customer_id");
		// El cliente registró su negocio con otra dirección y otra ubicación, y lo aprobaron
		UUID owner = user();
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name,
				  business_name, phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Negocio Registrado SAS', 'Negocio Registrado', '3000000000',
				  'registro@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class,
				owner, "8" + Math.abs(tag.hashCode() % 100_000_000), adminUser);
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, neighborhood,
				  municipality_id, latitude, longitude, customer_id)
				values (?, 'Avenida Nueva 5 # 6-7', 'Barrio Nuevo', ?, 2.93, -75.28, ?)""", registration,
				municipalityId, customerId);
		jdbc.update("""
				update customers.customer set address = 'Avenida Nueva 5 # 6-7', zone = 'Barrio Nuevo', latitude = 2.93,
				  longitude = -75.28, phone = '3000000000' where customer_id = ?""", customerId);

		String id = importFile(excel(HEADERS, List.of(row(code, "Negocio Registrado Renombrado", "Activo", 2.9273,
				-75.2819))));

		Map<String, Object> after = customer(code);
		assertThat(after.get("business_name")).isEqualTo("Negocio Registrado Renombrado");
		assertThat(after.get("address")).isEqualTo("Avenida Nueva 5 # 6-7");
		assertThat(after.get("zone")).isEqualTo("Barrio Nuevo");
		assertThat((BigDecimal) after.get("latitude")).isEqualByComparingTo("2.93");
		assertThat(after.get("phone")).isEqualTo("3000000000");
		// El ERP sigue con la dirección vieja: vuelve a la lista de cambios para cartera, una sola vez
		assertThat(jdbc.queryForList("""
				select changes::text from customers.erp_change
				where customer_id = ? and change_type = 'data_update' and exported_at is null""", String.class,
				customerId)).singleElement().asString().contains("Carrera Ficticia 10 # 20-30", "Avenida Nueva 5 # 6-7");
		assertThat(get(IMPORTS + "/" + id + "/issues").get("items").valueStream()
			.map(issue -> issue.get("field").asString())).contains("Dirección");

		importFile(excel(HEADERS, List.of(row(code, "Negocio Registrado Renombrado", "Activo", 2.9273, -75.2819),
				row("X-" + tag, "Otro", "Activo", 2.9, -75.2))));
		assertThat(jdbc.queryForObject("""
				select count(*) from customers.erp_change
				where customer_id = ? and change_type = 'data_update' and exported_at is null""", Integer.class,
				customerId)).isEqualTo(1);
	}

	/** El revisor decidió no llevar esa dirección al ERP: la diferencia es a propósito (HU-CUS-005 CA7). */
	@Test
	void whatTheReviewerKeptOutOfTheErpIsNotAskedAgain() {
		String code = "D-" + tag;
		importFile(excel(HEADERS, List.of(row(code, "Negocio Registrado", "Activo", 2.9273, -75.2819))));
		UUID customerId = (UUID) customer(code).get("customer_id");
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name,
				  business_name, phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Negocio Registrado SAS', 'Negocio Registrado', '3000000000',
				  'registro@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class,
				user(), "7" + Math.abs(tag.hashCode() % 100_000_000), adminUser);
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id, erp_sync_declined) values (?, 'Avenida Nueva 5 # 6-7', ?, ?, true)""", registration,
				municipalityId, customerId);
		jdbc.update("update customers.customer set address = 'Avenida Nueva 5 # 6-7' where customer_id = ?", customerId);

		String id = importFile(excel(HEADERS, List.of(row(code, "Negocio Registrado Dos", "Activo", 2.9273, -75.2819))));

		assertThat(customer(code).get("address")).isEqualTo("Avenida Nueva 5 # 6-7");
		assertThat(customer(code).get("business_name")).isEqualTo("Negocio Registrado Dos");
		assertThat(jdbc.queryForObject("select count(*) from customers.erp_change where customer_id = ?", Integer.class,
				customerId)).isZero();
		assertThat(get(IMPORTS + "/" + id + "/issues").get("items").valueStream()
			.map(issue -> issue.get("field").asString())).doesNotContain("Dirección");
	}

	@Test
	void aReportWithoutTheColumnsIsRejectedAndTheUploaderIsNotified() {
		String before = jdbc.queryForObject("select count(*)::text from customers.customer", String.class);
		String id = importFile(excel(List.of("Código", "Nombre Común"), List.of(List.of("Z-" + tag, "Sin columnas"))));

		JsonNode result = get(IMPORTS + "/" + id);
		assertThat(result.get("status").asString()).isEqualTo("rejected");
		assertThat(result.get("failureReason").asString()).contains("Faltan columnas", "Agencia");
		assertThat(jdbc.queryForObject("select count(*)::text from customers.customer", String.class)).isEqualTo(before);
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(jdbc.queryForList("""
					select n.link_path from notifications.notification n
					join notifications.notification_type t using (notification_type_id)
					where n.recipient_app_user_id = ? and t.code = 'erp_import_failed'""", String.class, adminUser))
				.containsExactly("/panel/erp/importaciones/" + id));

		// Un archivo que no es Excel no pasa de storage
		MvcTestResult notExcel = mvc.post()
			.uri("/api/v1/files/uploads")
			.header(HttpHeaders.AUTHORIZATION, admin)
			.multipart()
			.file(new MockMultipartFile("file", "clientes.xlsx", "application/octet-stream",
					"Código;Nombre".getBytes(StandardCharsets.UTF_8)))
			.param("category", "erp_report")
			.exchange();
		assertThat(notExcel).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

	@Test
	void startingAnImportChecksTheFileAndTheType() {
		byte[] content = excel(HEADERS, List.of(row("D-" + tag, "Duplicado", "Activo", 2.9, -75.2)));
		String fileId = upload(content);
		String body = "{\"reportType\": \"customers_master\", \"fileId\": \"" + fileId + "\", \"cutoffDate\": \""
				+ LocalDate.now(BOGOTA).minusDays(2) + "\"}";
		MvcTestResult first = start(admin, body);
		assertThat(first).hasStatus(HttpStatus.ACCEPTED);
		assertThat(read(first).get("cutoffDate").asString()).isEqualTo(LocalDate.now(BOGOTA).minusDays(2).toString());

		// El mismo archivo otra vez, aunque se suba de nuevo
		assertThat(start(admin, body)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String again = upload(content);
		MvcTestResult duplicate = start(admin,
				"{\"reportType\": \"customers_master\", \"fileId\": \"" + again + "\"}");
		assertThat(duplicate).hasStatus(HttpStatus.CONFLICT);
		assertThat(text(duplicate)).contains("already_imported", read(first).get("importId").asString());

		assertThat(text(start(admin, "{\"reportType\": \"stock\", \"fileId\": \"" + again + "\"}")))
			.contains("report_type_not_available");
		assertThat(text(start(admin,
				"{\"reportType\": \"customers_master\", \"fileId\": \"" + UUID.randomUUID() + "\"}")))
			.contains("file_not_usable");
		assertThat(text(start(admin, "{\"reportType\": \"customers_master\", \"fileId\": \"" + again
				+ "\", \"cutoffDate\": \"" + LocalDate.now(BOGOTA).plusDays(1) + "\"}")))
			.contains("invalid_cutoff_date");
		assertThat(start(admin, "{\"reportType\": \"customers_master\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(start(admin, "{\"reportType\": \"otro\", \"fileId\": \"" + again + "\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		String advisor = token(user(), "sales_advisor");
		assertThat(start(advisor, body)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri(IMPORTS).header(HttpHeaders.AUTHORIZATION, advisor).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
		while (processing.runNext()) {
			// Deja procesadas las que quedaron en espera
		}
	}

	@Test
	void theAdminSeesTheImports() {
		String id = importFile(excel(HEADERS, List.of(row("L-" + tag, "Para la lista", "Activo", 2.9, -75.2))));

		JsonNode list = get(IMPORTS + "?reportType=customers_master&size=100");
		assertThat(list.get("items").valueStream().map(item -> item.get("importId").asString())).contains(id);
		assertThat(list.get("page").get("size").asInt()).isEqualTo(100);
		assertThat(get(IMPORTS + "?status=rejected&size=100").get("items").valueStream()
			.map(item -> item.get("importId").asString())).doesNotContain(id);
		assertThat(mvc.get().uri(IMPORTS + "?size=0").header(HttpHeaders.AUTHORIZATION, admin).exchange())
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(IMPORTS + "/" + id + "/issues?page=-1").header(HttpHeaders.AUTHORIZATION, admin)
			.exchange()).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mvc.get().uri(IMPORTS + "/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, admin)
			.exchange()).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri(IMPORTS + "/" + UUID.randomUUID() + "/issues").header(HttpHeaders.AUTHORIZATION, admin)
			.exchange()).hasStatus(HttpStatus.NOT_FOUND);

		// Los clientes de la plataforma que no vinieron quedan en un aviso de todo el archivo
		JsonNode fileLevel = get(IMPORTS + "/" + id + "/issues").get("items").get(0);
		assertThat(fileLevel.get("rowNumber").isNull()).isTrue();
		assertThat(fileLevel.get("detail").asString()).contains("no vienen en el reporte");
	}

}
