package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.AccessTokens;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-002 CA8: cartera descarga la lista de cambios para el ERP, la carga allá y la marca como cargada. Todos los
 * datos son ficticios. Antes de cada prueba se dan por cargados los pendientes de otras pruebas.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class ErpChangesTests {

	private static final String CHANGES = "/api/v1/customers/erp-changes";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AccessTokens accessTokens;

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

	private UUID billingUser;

	private String billing;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		billingUser = user();
		billing = token(billingUser, "billing");
		jdbc.update("update customers.erp_change set exported_at = now(), exported_by = ? where exported_at is null",
				billingUser);
	}

	private UUID user() {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"cartera-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + accessTokens.issue(userId, UUID.randomUUID(), List.of(roles), clock.instant());
	}

	/** Un cliente del ERP con un cambio pendiente; devuelve el id del cambio. */
	private long change(String erpCode, String type, String changes) {
		UUID customer = jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, tax_id, agency_id)
				values (?, 'Tienda de Ejemplo', '900111222-3', 1) returning customer_id""", UUID.class, erpCode);
		return jdbc.queryForObject("""
				insert into customers.erp_change (customer_id, change_type, changes)
				values (?, ?::customers.erp_change_type_enum, ?::jsonb) returning erp_change_id""", Long.class,
				customer, type, changes);
	}

	private static String code() {
		return "C-" + UUID.randomUUID().toString().substring(0, 8);
	}

	private MvcTestResult get(String token, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private MvcTestResult mark(String token, String body) {
		return mvc.post()
			.uri(CHANGES + "/mark-exported")
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private static String text(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private JsonNode read(MvcTestResult result) {
		return json.readTree(text(result));
	}

	@Test
	void creditSeesThePendingChangesOldestFirst() {
		String firstCode = code();
		long first = change(firstCode, "data_update", """
				[{"field": "address", "erpValue": "Carrera 9 # 9-9", "newValue": "Calle 1 # 2-3"}]""");
		long second = change(code(), "new_customer", """
				[{"field": "erpCode", "erpValue": null, "newValue": "N-1"}]""");

		JsonNode page = read(get(billing, CHANGES));
		assertThat(page.get("items").valueStream().map(item -> item.get("changeId").asLong()))
			.containsExactly(first, second);
		JsonNode item = page.get("items").get(0);
		assertThat(item.get("erpCode").asString()).isEqualTo(firstCode);
		assertThat(item.get("changeType").asString()).isEqualTo("data_update");
		assertThat(item.get("changes").get(0).get("newValue").asString()).isEqualTo("Calle 1 # 2-3");
		assertThat(page.get("page").get("totalElements").asLong()).isEqualTo(2);

		// Solo cartera y el administrador
		assertThat(get(token(user(), "sales_advisor"), CHANGES)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(billing, CHANGES + "?size=0")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void theDownloadOpensInExcelWithOneRowPerField() {
		String erpCode = code();
		long id = change(erpCode, "data_update", """
				[{"field": "address", "erpValue": "Carrera 9 # 9-9", "newValue": "=HIPERVINCULO(\\"x\\")"},
				 {"field": "longitude", "erpValue": "-75", "newValue": "-75.2819"}]""");

		MvcTestResult result = get(billing, CHANGES + "/export");
		assertThat(result).hasStatusOk();
		assertThat(result.getResponse().getContentType()).startsWith("text/csv");
		assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
			.startsWith("attachment; filename=\"cambios-erp-");
		String csv = text(result);
		// Con BOM, para que Excel lea las tildes; separado por punto y coma, como lo abre Excel en español
		assertThat(csv).startsWith("﻿cambio;tipo;codigo_erp;documento;campo;valor_erp;valor_nuevo;fecha\r\n");
		// Una fila por campo; lo que empieza como fórmula se neutraliza, los números negativos no
		assertThat(csv).contains(id + ";data_update;" + erpCode + ";900111222-3;address;Carrera 9 # 9-9;"
				+ "\"'=HIPERVINCULO(\"\"x\"\")\";");
		assertThat(csv).contains(id + ";data_update;" + erpCode + ";900111222-3;longitude;-75;-75.2819;");
		// Descargar no marca nada
		assertThat(read(get(billing, CHANGES)).get("items")).hasSize(1);
	}

	@Test
	void creditMarksWhatItLoadedInTheErp() {
		long loaded = change(code(), "data_update", """
				[{"field": "phone", "erpValue": "3110000000", "newValue": "3000000000"}]""");
		long pending = change(code(), "data_update", """
				[{"field": "email", "erpValue": "viejo@example.com", "newValue": "tienda@example.com"}]""");

		assertThat(mark(billing, "{\"changeIds\": [%d]}".formatted(loaded))).hasStatus(HttpStatus.NO_CONTENT);
		// Marcarlo otra vez no cambia nada
		assertThat(mark(billing, "{\"changeIds\": [%d]}".formatted(loaded))).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(read(get(billing, CHANGES)).get("items").valueStream().map(item -> item.get("changeId").asLong()))
			.containsExactly(pending);
		JsonNode exported = read(get(billing, CHANGES + "?exported=true&size=100")).get("items");
		JsonNode mine = exported.valueStream()
			.filter(item -> item.get("changeId").asLong() == loaded)
			.findFirst()
			.orElseThrow();
		assertThat(mine.get("exportedAt").isNull()).isFalse();
		assertThat(jdbc.queryForObject("""
				select count(*) from security.audit_log
				where module = 'customers' and action = 'erp_change.mark_exported' and app_user_id = ?""",
				Integer.class, billingUser)).isEqualTo(1);

		assertThat(mark(billing, "{\"changeIds\": [%d, 999999999]}".formatted(pending)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(mark(billing, "{\"changeIds\": []}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mark(token(user(), "sales_advisor"), "{\"changeIds\": [%d]}".formatted(pending)))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

}
