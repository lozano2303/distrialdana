package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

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
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-005 CA1 y CA2: el cliente ve todo lo que registró, y el teléfono y el correo cambian al instante en sus
 * sucursales, con su línea para el ERP. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class MyBusinessContactTests {

	private static final String MINE = "/api/v1/customers/me/business-registration";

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

	private UUID owner;

	private String ownerToken;

	private UUID registration;

	private UUID first;

	private UUID second;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		owner = user(UserType.CUSTOMER);
		ownerToken = token(owner, "customer");
		first = customer();
		second = customer();
		registration = registration(owner);
		branch(registration, "Calle 1 # 2-3", first);
		branch(registration, "Carrera 5 # 6-7", second);
	}

	private UUID user(UserType type) {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), type,
				"contacto-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + testSessions.issue(userId, List.of(roles), clock.instant());
	}

	private UUID registration(UUID userId) {
		return jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class, userId,
				"9" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", userId);
	}

	/** El nombre del ERP es otro: el cliente no lo debe ver. */
	private UUID customer() {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, phone, email, agency_id)
				values (?, 'Nombre Solo Del ERP', '3000000000', 'tienda@example.com', 1) returning customer_id""",
				UUID.class, "T-" + UUID.randomUUID().toString().substring(0, 8));
	}

	private void branch(UUID registrationId, String address, UUID customerId) {
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id) values (?, ?, (select min(municipality_id) from locations.municipality), ?)""",
				registrationId, address, customerId);
	}

	private MvcTestResult change(String token, String phone, String email) {
		return mvc.put()
			.uri(MINE + "/contact")
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"phone\": \"%s\", \"email\": \"%s\"}".formatted(phone, email))
			.exchange();
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private List<String> erpLines(UUID customerId) {
		return jdbc.queryForList("""
				select string_agg((c ->> 'field') || ': ' || (c ->> 'erpValue') || ' → ' || (c ->> 'newValue'), ', '
				                  order by c ->> 'field')
				from customers.erp_change e cross join lateral jsonb_array_elements(e.changes) c
				where e.customer_id = ? group by e.erp_change_id order by e.erp_change_id""", String.class, customerId);
	}

	private String contact(UUID customerId) {
		return jdbc.queryForObject("select phone || ' ' || email from customers.customer where customer_id = ?",
				String.class, customerId);
	}

	@Test
	void theCustomerSeesEverythingRegisteredAndNothingFromTheErp() {
		MvcTestResult result = mvc.get().uri(MINE).header(HttpHeaders.AUTHORIZATION, ownerToken).exchange();
		JsonNode mine = read(result);
		assertThat(mine.get("documentType").asString()).isEqualTo("NIT");
		assertThat(mine.get("taxId").asString()).startsWith("9").endsWith("-1");
		assertThat(mine.get("legalName").asString()).isEqualTo("Comercializadora de Ejemplo");
		assertThat(mine.get("businessName").asString()).isEqualTo("Tienda de Ejemplo");
		assertThat(mine.get("phone").asString()).isEqualTo("3000000000");
		assertThat(mine.get("email").asString()).isEqualTo("tienda@example.com");
		assertThat(result).bodyText().doesNotContain("Solo Del ERP").doesNotContain("T-");
	}

	@Test
	void thePhoneAndTheEmailChangeRightAwayInEveryBranch() {
		JsonNode changed = read(change(ownerToken, " 3101112233 ", "nuevo@example.com"));
		assertThat(changed.get("phone").asString()).isEqualTo("3101112233");
		assertThat(changed.get("email").asString()).isEqualTo("nuevo@example.com");
		assertThat(changed.get("status").asString()).isEqualTo("approved");
		// Sigue comprando como antes
		assertThat(changed.get("branches").get(0).get("canReserve").asBoolean()).isTrue();

		String line = "email: tienda@example.com → nuevo@example.com, phone: 3000000000 → 3101112233";
		for (UUID customerId : List.of(first, second)) {
			assertThat(contact(customerId)).isEqualTo("3101112233 nuevo@example.com");
			assertThat(erpLines(customerId)).containsExactly(line);
		}
		assertThat(audits()).singleElement().asString()
			.contains("3000000000", "tienda@example.com", "3101112233", "nuevo@example.com");

		// Otro cambio agrega otra línea, que parte de lo que dejó la anterior y solo lleva lo que cambió
		read(change(ownerToken, "3104445566", "nuevo@example.com"));
		assertThat(erpLines(first)).containsExactly(line, "phone: 3101112233 → 3104445566");
	}

	@Test
	void withoutAChangeNothingHappens() {
		read(change(ownerToken, "3000000000", "tienda@example.com"));
		assertThat(erpLines(first)).isEmpty();
		assertThat(audits()).isEmpty();
	}

	/** Escribirlo con espacios cambia cómo se ve, pero para el ERP es el mismo teléfono. */
	@Test
	void theSamePhoneWithSpacesIsNotAChangeForTheErp() {
		assertThat(read(change(ownerToken, "300 000 0000", "tienda@example.com")).get("phone").asString())
			.isEqualTo("300 000 0000");
		assertThat(erpLines(first)).isEmpty();
	}

	@Test
	void onlyTheOwnerOfAnApprovedBusinessChangesIt() {
		// La cuenta de otro cliente cambia lo suyo, nunca esto
		UUID other = user(UserType.CUSTOMER);
		String otherToken = token(other, "customer");
		assertThat(change(otherToken, "3101112233", "otro@example.com")).hasStatus(HttpStatus.NOT_FOUND);
		registration(other);
		assertThat(change(otherToken, "3101112233", "otro@example.com")).hasStatusOk();
		assertThat(contact(first)).isEqualTo("3000000000 tienda@example.com");
		assertThat(change(token(user(UserType.INTERNAL), "admin"), "3101112233", "otro@example.com"))
			.hasStatus(HttpStatus.FORBIDDEN);

		for (String status : List.of("pending", "new_customer", "rejected", "revoked")) {
			jdbc.update("update customers.business_registration set status = ?::customers.registration_status_enum"
					+ " where business_registration_id = ?", status, registration);
			assertThat(change(ownerToken, "3101112233", "nuevo@example.com")).hasStatus(HttpStatus.CONFLICT)
				.bodyJson().extractingPath("$.code").isEqualTo("registration_not_approved");
		}
		assertThat(contact(first)).isEqualTo("3000000000 tienda@example.com");
	}

	@Test
	void wrongDataIsRejected() {
		for (String phone : List.of("", "123", "no-es-telefono")) {
			assertThat(change(ownerToken, phone, "nuevo@example.com")).hasStatus(HttpStatus.BAD_REQUEST);
		}
		assertThat(change(ownerToken, "3101112233", "sin-arroba")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(change(ownerToken, "3101112233", "")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	/** Dos ventanas a la vez: las dos quedan, una detrás de la otra, y la lista del ERP cuenta la misma historia. */
	@Test
	void twoChangesAtTheSameTimeAreAppliedOneAfterTheOther() throws Exception {
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Callable<MvcTestResult>> calls = List.of(
					() -> change(ownerToken, "3101112233", "tienda@example.com"),
					() -> change(ownerToken, "3104445566", "tienda@example.com"));
			for (Future<MvcTestResult> call : pool.invokeAll(calls)) {
				assertThat(call.get()).hasStatusOk();
			}
		}
		String last = jdbc.queryForObject(
				"select phone from customers.business_registration where business_registration_id = ?", String.class,
				registration);
		String previous = last.equals("3101112233") ? "3104445566" : "3101112233";
		for (UUID customerId : List.of(first, second)) {
			assertThat(contact(customerId)).startsWith(last);
			assertThat(erpLines(customerId)).containsExactly("phone: 3000000000 → " + previous,
					"phone: " + previous + " → " + last);
		}
	}

	private List<String> audits() {
		return jdbc.queryForList("""
				select old_values::text || ' ' || new_values::text from security.audit_log
				where action = 'business_registration.update_contact' and app_user_id = ? and entity_id = ?""",
				String.class, owner, registration.toString());
	}

}
