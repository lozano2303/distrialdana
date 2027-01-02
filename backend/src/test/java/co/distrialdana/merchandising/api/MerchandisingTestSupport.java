package co.distrialdana.merchandising.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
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
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Lo que comparten las pruebas de mercadeo: cuentas, clientes y peticiones. Todos los datos son ficticios. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
abstract class MerchandisingTestSupport {

	static final String BASE = "/api/v1/merchandising";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JsonMapper json;

	String coordinator;

	String admin;

	/** Una palabra que solo existe en los datos de esta prueba. */
	String tag;

	@BeforeEach
	void prepare() {
		clock.set(Instant.now());
		coordinator = token("marketing_coordinator");
		admin = token("admin");
		tag = "Prueba" + UUID.randomUUID().toString().substring(0, 8);
	}

	/** Una cuenta interna con sus roles en la base y, si trae nombre, con su perfil. */
	UUID staff(String firstName, String lastName, String... roles) {
		UUID id = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"personal-" + UUID.randomUUID() + "@example.com")).getId());
		for (String role : roles) {
			jdbc.update("""
					insert into security.user_role (app_user_id, role_id)
					select ?, role_id from security.role where code = ?""", id, role);
		}
		if (firstName != null) {
			jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, ?, ?)", id,
					firstName, lastName);
		}
		return id;
	}

	UUID merchandiser(String firstName) {
		return staff(firstName, tag, "merchandiser");
	}

	String token(String role) {
		return token(staff(null, null, role), role);
	}

	String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), clock.instant());
	}

	UUID customer(String name) {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, tax_id, phone, email, agency_id, municipality_id,
				                                zone, address, is_active)
				values (?, ?, '900111222-3', '3000000000', 'tienda@example.com', 1,
				        (select m.municipality_id from locations.municipality m join locations.department d using (department_id)
				         where m.name = 'Neiva' and d.name = 'Huila'), 'Centro', 'Calle 1 # 2-3', true)
				returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), name + " " + tag);
	}

	void deactivate(UUID customerId) {
		jdbc.update("update customers.customer set is_active = false, deactivated_at = now() where customer_id = ?",
				customerId);
	}

	/** La sucursal de un negocio aprobado que el administrador deshabilitó (HU-CUS-007). */
	void disableBranch(UUID customerId) {
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', now()) returning business_registration_id""", UUID.class,
				UUID.randomUUID(), "9" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1");
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id, disabled_at, disabled_by, disabled_reason)
				values (?, 'Calle 1 # 2-3', (select min(municipality_id) from locations.municipality), ?, now(), ?, 'Cerró')""",
				registration, customerId, UUID.randomUUID());
	}

	MvcTestResult get(String token, String path) {
		return mvc.get().uri(BASE + path).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	MvcTestResult put(String token, String path, String ifMatch, String body) {
		var request = mvc.put()
			.uri(BASE + path)
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body);
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	static String tagOf(MvcTestResult result) {
		return result.getResponse().getHeader(HttpHeaders.ETAG);
	}

	void assertProblem(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status);
		assertThat(json.readTree(result.getResponse().getContentAsByteArray()).get("code").asString()).isEqualTo(code);
	}

	static List<String> texts(JsonNode array, String field) {
		return array.valueStream().map(item -> item.get(field).asString()).toList();
	}

}
