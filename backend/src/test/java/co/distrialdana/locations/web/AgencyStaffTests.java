package co.distrialdana.locations.web;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Q-054: el administrador asigna quién trabaja en cada agencia. Todos los datos son ficticios. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class AgencyStaffTests {

	private static final String AGENCIES = "/api/v1/locations/agencies";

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

	private UUID adminUser;

	private String admin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		adminUser = user(UserType.INTERNAL, "active");
		admin = "Bearer " + accessTokens.issue(adminUser, UUID.randomUUID(), List.of("admin"), clock.instant());
	}

	/** Una cuenta con sus roles en la base, que es de donde salen en el personal. */
	private UUID user(UserType type, String status, String... roles) {
		UUID id = tx.execute(t -> users.save(new AppUser(statuses.findByCode(status).orElseThrow(), type,
				"personal-" + UUID.randomUUID() + "@example.com")).getId());
		for (String role : roles) {
			jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
					id, role);
		}
		return id;
	}

	private int agency(boolean active) {
		return jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id, is_active)
				values (?, (select min(municipality_id) from locations.municipality), ?) returning agency_id""",
				Integer.class, "Agencia Ficticia " + UUID.randomUUID(), active);
	}

	private MvcTestResult put(String token, int agencyId, String body) {
		return mvc.put()
			.uri(AGENCIES + "/" + agencyId + "/staff")
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private static String ids(UUID... ids) {
		return "{\"userIds\": [" + String.join(", ", java.util.Arrays.stream(ids).map(id -> "\"" + id + "\"").toList())
				+ "]}";
	}

	private List<UUID> staff(int agencyId) {
		MvcTestResult result = mvc.get().uri(AGENCIES + "/" + agencyId + "/staff").header(HttpHeaders.AUTHORIZATION, admin)
			.exchange();
		assertThat(result).hasStatusOk();
		JsonNode items = json.readTree(result.getResponse().getContentAsByteArray()).get("items");
		return items.valueStream().map(item -> UUID.fromString(item.get("userId").asString())).toList();
	}

	@Test
	void theAdminAssignsTheStaffOfEachAgency() {
		int north = agency(true);
		int south = agency(true);
		UUID advisor = user(UserType.INTERNAL, "active", "sales_advisor");
		UUID billing = user(UserType.INTERNAL, "active", "billing");

		assertThat(put(admin, north, ids(advisor, billing))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(staff(north)).containsExactlyInAnyOrder(advisor, billing);

		MvcTestResult result = mvc.get().uri(AGENCIES + "/" + north + "/staff").header(HttpHeaders.AUTHORIZATION, admin)
			.exchange();
		JsonNode member = json.readTree(result.getResponse().getContentAsByteArray()).get("items").valueStream()
			.filter(item -> item.get("userId").asString().equals(advisor.toString())).findFirst().orElseThrow();
		assertThat(member.get("email").asString()).startsWith("personal-");
		assertThat(member.get("roles").valueStream().map(JsonNode::asString)).containsExactly("sales_advisor");

		// Cada persona está en una sola agencia: pasar al asesor al sur lo saca del norte
		assertThat(put(admin, south, ids(advisor))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(staff(north)).containsExactly(billing);
		assertThat(staff(south)).containsExactly(advisor);

		// Lo que no viene queda sin agencia
		assertThat(put(admin, north, ids())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(staff(north)).isEmpty();
		assertThat(jdbc.queryForObject("""
				select count(*) from security.audit_log
				where module = 'locations' and action = 'agency_staff.update' and app_user_id = ?""", Integer.class,
				adminUser)).isEqualTo(3);
	}

	@Test
	void anAgencyWithStaffIsNotDeactivated() {
		int agency = agency(true);
		assertThat(put(admin, agency, ids(user(UserType.INTERNAL, "active", "sales_advisor"))))
			.hasStatus(HttpStatus.NO_CONTENT);

		MvcTestResult deactivate = mvc.patch().uri(AGENCIES + "/" + agency).header(HttpHeaders.AUTHORIZATION, admin)
			.contentType(MediaType.APPLICATION_JSON).content("{\"isActive\": false}").exchange();
		assertThat(deactivate).hasStatus(HttpStatus.CONFLICT);
		assertThat(new String(deactivate.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8))
			.contains("agency_has_staff");

		assertThat(put(admin, agency, ids())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.patch().uri(AGENCIES + "/" + agency).header(HttpHeaders.AUTHORIZATION, admin)
			.contentType(MediaType.APPLICATION_JSON).content("{\"isActive\": false}").exchange()).hasStatusOk();
	}

	@Test
	void onlyActiveInternalAccountsWorkInAnActiveAgency() {
		int agency = agency(true);
		UUID customer = user(UserType.CUSTOMER, "active", "customer");
		UUID inactive = user(UserType.INTERNAL, "inactive", "sales_advisor");

		assertThat(put(admin, agency, ids(customer))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(put(admin, agency, ids(inactive))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(put(admin, agency, ids(UUID.randomUUID()))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(put(admin, agency(false), ids(user(UserType.INTERNAL, "active", "sales_advisor"))))
			.hasStatus(HttpStatus.CONFLICT);
		// Dejar sin personal una agencia inactiva sí se puede
		assertThat(put(admin, agency(false), ids())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(put(admin, 32000, ids())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(put(admin, 0, ids())).hasStatus(HttpStatus.NOT_FOUND);
		for (String missing : List.of("32000", "0", "40000")) {
			assertThat(mvc.get().uri(AGENCIES + "/" + missing + "/staff").header(HttpHeaders.AUTHORIZATION, admin)
				.exchange()).hasStatus(HttpStatus.NOT_FOUND);
		}

		// Mandar el mismo personal no cambia nada ni deja otra entrada en la auditoría
		UUID advisorUser = user(UserType.INTERNAL, "active", "sales_advisor");
		assertThat(put(admin, agency, ids(advisorUser))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(put(admin, agency, ids(advisorUser))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(jdbc.queryForObject("""
				select count(*) from security.audit_log
				where action = 'agency_staff.update' and entity_id = ?""", Integer.class, Integer.toString(agency)))
			.isEqualTo(1);

		String advisor = "Bearer " + accessTokens.issue(user(UserType.INTERNAL, "active"), UUID.randomUUID(),
				List.of("sales_advisor"), clock.instant());
		assertThat(put(advisor, agency, ids())).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri(AGENCIES + "/" + agency + "/staff").header(HttpHeaders.AUTHORIZATION, advisor)
			.exchange()).hasStatus(HttpStatus.FORBIDDEN);
	}

}
