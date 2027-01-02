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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.locations.AgencyCoverageChanged;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/** HU-LOC-001: buscar municipios, ver las agencias y que solo el administrador cambie la cobertura. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class LocationsControllerTests {

	private static final String BASE = "/api/v1/locations";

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

	private UUID adminId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		adminId = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.INTERNAL, "ubicaciones-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(String... roles) {
		return "Bearer " + testSessions.issue(adminId, List.of(roles), clock.instant());
	}

	private int municipality(String daneCode) {
		return jdbc.queryForObject("select municipality_id from locations.municipality where dane_code = ?",
				Integer.class, daneCode);
	}

	private MvcTestResult send(String method, String path, String token, String json, String ifMatch) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(BASE + path);
			case "PATCH" -> mvc.patch().uri(BASE + path);
			default -> mvc.put().uri(BASE + path);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(json);
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	private int createAgency(String name, String daneCode) {
		MvcTestResult created = send("POST", "/agencies", token("admin"),
				"{\"name\": \"%s\", \"municipalityId\": %d}".formatted(name, municipality(daneCode)), null);
		assertThat(created).hasStatus(HttpStatus.CREATED);
		return Integer.parseInt(created.getResponse().getHeader(HttpHeaders.LOCATION).replaceAll(".*/", ""));
	}

	private static String name() {
		return "Agencia de prueba " + UUID.randomUUID().toString().substring(0, 8);
	}

	@Test
	void theTerritoryIsPublicAndLoadedFromTheDane() {
		assertThat(mvc.get().uri(BASE + "/departments").exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.CACHE_CONTROL, "max-age=86400, public")
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(33));
		assertThat(jdbc.queryForObject("select count(*) from locations.municipality", Integer.class)).isEqualTo(1122);
	}

	@Test
	void municipalitiesAreFoundWithOrWithoutAccents() {
		// CA2: sin tildes, con mayúsculas o con ellas, el mismo municipio
		for (String q : List.of("bogota", "BOGOTÁ", " Bogotá ")) {
			assertThat(mvc.get().uri(BASE + "/municipalities").param("q", q).exchange()).hasStatus(HttpStatus.OK)
				.bodyJson()
				.hasPathSatisfying("$.items[0].daneCode", value -> value.assertThat().isEqualTo("11001"))
				.hasPathSatisfying("$.items[0].departmentName", value -> value.assertThat().isEqualTo("Bogotá, D.C."));
		}
		// Los que empiezan por lo buscado van primero; un % no es comodín
		assertThat(mvc.get().uri(BASE + "/municipalities").param("q", "san").param("size", "5").exchange())
			.bodyJson()
			.hasPathSatisfying("$.items[0].name", value -> value.assertThat().asString().startsWith("San"))
			.hasPathSatisfying("$.page.size", value -> value.assertThat().isEqualTo(5));
		assertThat(mvc.get().uri(BASE + "/municipalities").param("q", "%").exchange()).bodyJson()
			.hasPathSatisfying("$.page.totalElements", value -> value.assertThat().isEqualTo(0));

		Integer huila = jdbc.queryForObject("select department_id from locations.department where dane_code = '41'",
				Integer.class);
		assertThat(mvc.get().uri(BASE + "/municipalities").param("departmentId", huila.toString()).param("size", "100")
			.exchange()).bodyJson()
			.hasPathSatisfying("$.page.totalElements", value -> value.assertThat().isEqualTo(37));
		assertThat(mvc.get().uri(BASE + "/municipalities").param("size", "101").exchange())
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void onlyInternalRolesSeeTheAgenciesAndOnlyAdminsChangeThem() {
		assertThat(mvc.get().uri(BASE + "/agencies").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri(BASE + "/agencies").header(HttpHeaders.AUTHORIZATION, token("customer")).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri(BASE + "/agencies").header(HttpHeaders.AUTHORIZATION, token("merchandiser")).exchange())
			.hasStatus(HttpStatus.OK);

		// CA4: quien no es administrador no cambia nada
		int agency = createAgency(name(), "41001");
		String coordinator = token("marketing_coordinator");
		assertThat(mvc.get().uri(BASE + "/agencies").header(HttpHeaders.AUTHORIZATION, coordinator).exchange())
			.hasStatus(HttpStatus.OK);
		assertThat(mvc.get().uri(BASE + "/agencies/" + agency).header(HttpHeaders.AUTHORIZATION, coordinator).exchange())
			.hasStatus(HttpStatus.OK);
		assertThat(mvc.get()
			.uri(BASE + "/agencies/" + agency + "/staff")
			.header(HttpHeaders.AUTHORIZATION, coordinator)
			.exchange()).hasStatus(HttpStatus.FORBIDDEN);
		String advisor = token("sales_advisor");
		assertThat(send("POST", "/agencies", advisor, "{\"name\": \"X\", \"municipalityId\": 1}", null))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send("PATCH", "/agencies/" + agency, advisor, "{\"isActive\": false}", null))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send("PUT", "/agencies/" + agency + "/coverage", advisor, "{\"municipalityIds\": []}", null))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	/** CA5: Contacto ve sin sesión los municipios de cada agencia activa, de la misma cobertura del panel. */
	@Test
	void theCoverageOfActiveAgenciesIsPublic() {
		int active = createAgency(name(), "41006");
		int inactive = createAgency(name(), "41020");
		String admin = token("admin");
		assertThat(send("PUT", "/agencies/" + active + "/coverage", admin,
				"{\"municipalityIds\": [%d, %d]}".formatted(municipality("41013"), municipality("41006")), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("PATCH", "/agencies/" + inactive, admin, "{\"isActive\": false}", null)).hasStatus(HttpStatus.OK);

		String mine = "$.items[?(@.agencyId == %d)]".formatted(active);
		assertThat(mvc.get().uri(BASE + "/coverage").exchange()).hasStatus(HttpStatus.OK)
			.hasHeader(HttpHeaders.CACHE_CONTROL, "max-age=300, public")
			.bodyJson()
			.hasPathSatisfying(mine + ".municipalityName", value -> value.assertThat().asArray().containsExactly("Acevedo"))
			.hasPathSatisfying(mine + ".departmentName", value -> value.assertThat().asArray().containsExactly("Huila"))
			.hasPathSatisfying(mine + ".municipalities[*].name",
					value -> value.assertThat().asArray().containsExactly("Acevedo", "Agrado"))
			.hasPathSatisfying("$.items[?(@.agencyId == %d)]".formatted(inactive),
					value -> value.assertThat().asArray().isEmpty());
	}

	@Test
	void aMunicipalityMovesToAnotherAgency() {
		int pitalito = municipality("41551");
		int garzon = municipality("41298");
		int laPlata = municipality("41396");
		// Otras pruebas toman cualquier municipio sin cobertura: estos tres empiezan sin agencia, corra antes la que corra
		jdbc.update("delete from locations.agency_coverage where municipality_id in (?, ?, ?)", pitalito, garzon,
				laPlata);
		int first = createAgency(name(), "41551");
		int second = createAgency(name(), "41298");
		String admin = token("admin");

		// CA3: sin agencia, el municipio está fuera de cobertura
		assertThat(mvc.get().uri(BASE + "/municipalities").param("q", "pitalito").exchange()).bodyJson()
			.hasPathSatisfying("$.items[0].agencyId", value -> value.assertThat().isNull());

		assertThat(send("PUT", "/agencies/" + first + "/coverage", admin,
				"{\"municipalityIds\": [%d, %d]}".formatted(pitalito, garzon), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		events.clear();
		String tag = mvc.get().uri(BASE + "/agencies/" + second).header(HttpHeaders.AUTHORIZATION, admin).exchange()
			.getResponse().getHeader(HttpHeaders.ETAG);
		assertThat(send("PUT", "/agencies/" + second + "/coverage", admin,
				"{\"municipalityIds\": [%d, %d]}".formatted(garzon, laPlata), tag))
			.hasStatus(HttpStatus.NO_CONTENT);

		// Garzón pasó de la primera a la segunda; La Plata entró a la cobertura
		assertThat(events.stream(AgencyCoverageChanged.class)).containsExactlyInAnyOrder(
				new AgencyCoverageChanged(garzon, first, second, adminId),
				new AgencyCoverageChanged(laPlata, null, second, adminId));
		assertThat(mvc.get().uri(BASE + "/municipalities").param("q", "garzon").exchange()).bodyJson()
			.hasPathSatisfying("$.items[0].agencyId", value -> value.assertThat().isEqualTo(second));
		assertThat(mvc.get().uri(BASE + "/agencies/" + first).header(HttpHeaders.AUTHORIZATION, admin).exchange())
			.bodyJson()
			.hasPathSatisfying("$.coverage.length()", value -> value.assertThat().isEqualTo(1));
		assertThat(jdbc.queryForObject("""
				select count(*) from security.audit_log
				where module = 'locations' and action = 'agency_coverage.update' and app_user_id = ?
				""", Integer.class, adminId)).isEqualTo(2);

		// La versión vieja ya no sirve
		assertThat(send("PUT", "/agencies/" + second + "/coverage", admin, "{\"municipalityIds\": []}", tag))
			.hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(send("PUT", "/agencies/" + second + "/coverage", admin, "{\"municipalityIds\": [32000]}", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("unknown_municipality"));
	}

	@Test
	void theAgencyRulesHold() {
		jdbc.update("update locations.agency set is_headquarters = false");
		String admin = token("admin");
		String hqName = name();
		MvcTestResult hq = send("POST", "/agencies", admin,
				"{\"name\": \"%s\", \"municipalityId\": %d, \"isHeadquarters\": true}".formatted(hqName,
						municipality("41001")), null);
		assertThat(hq).hasStatus(HttpStatus.CREATED).bodyJson()
			.hasPathSatisfying("$.isHeadquarters", value -> value.assertThat().isEqualTo(true))
			.hasPathSatisfying("$.municipalityName", value -> value.assertThat().isEqualTo("Neiva"));
		int hqId = Integer.parseInt(hq.getResponse().getHeader(HttpHeaders.LOCATION).replaceAll(".*/", ""));

		int other = createAgency(name(), "41615");
		assertThat(send("PATCH", "/agencies/" + other, admin, "{\"isHeadquarters\": true}", null))
			.hasStatus(HttpStatus.CONFLICT).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("headquarters_exists"));
		assertThat(send("POST", "/agencies", admin,
				"{\"name\": \"%s\", \"municipalityId\": %d}".formatted(hqName.toUpperCase(), municipality("41001")),
				null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send("PATCH", "/agencies/" + hqId, admin, "{\"isActive\": false}", null))
			.hasStatus(HttpStatus.CONFLICT).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("headquarters_inactive"));

		// Con municipios no se desactiva; sin ellos sí, y ya no recibe más
		assertThat(send("PUT", "/agencies/" + other + "/coverage", admin,
				"{\"municipalityIds\": [%d]}".formatted(municipality("41615")), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("PATCH", "/agencies/" + other, admin, "{\"isActive\": false}", null))
			.hasStatus(HttpStatus.CONFLICT).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("agency_has_coverage"));
		assertThat(send("PUT", "/agencies/" + other + "/coverage", admin, "{\"municipalityIds\": []}", null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("PATCH", "/agencies/" + other, admin, "{\"isActive\": false}", null))
			.hasStatus(HttpStatus.OK).bodyJson()
			.hasPathSatisfying("$.isActive", value -> value.assertThat().isEqualTo(false));
		assertThat(send("PUT", "/agencies/" + other + "/coverage", admin,
				"{\"municipalityIds\": [%d]}".formatted(municipality("41615")), null))
			.hasStatus(HttpStatus.CONFLICT).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("agency_inactive"));

		assertThat(send("POST", "/agencies", admin, "{\"name\": \" \", \"municipalityId\": 1}", null))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send("PATCH", "/agencies/9999", admin, "{\"isActive\": true}", null))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

}
