package co.distrialdana.merchandising.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import tools.jackson.databind.JsonNode;

/** HU-MER-001: armar la ruta base de un mercaderista (12-ux-ui/marketing-routes.md). */
class BaseRouteApiTests extends MerchandisingTestSupport {

	private UUID merchandiser;

	private String route;

	@BeforeEach
	void setUp() {
		merchandiser = merchandiser("Camila");
		route = "/merchandisers/" + merchandiser + "/base-route";
	}

	private static String visit(int week, int day, int position, int minutes, UUID customer) {
		return """
				{"cycleWeek": %d, "dayOfWeek": %d, "position": %d, "type": "visit", "durationMinutes": %d, "customerId": "%s"}"""
			.formatted(week, day, position, minutes, customer);
	}

	private static String lunch(int position) {
		return """
				{"cycleWeek": 1, "dayOfWeek": 1, "position": %d, "type": "lunch", "durationMinutes": 120}"""
			.formatted(position);
	}

	private static String items(String... items) {
		return "{\"items\": [" + String.join(", ", items) + "]}";
	}

	private String currentTag() {
		return tagOf(get(coordinator, route));
	}

	private MvcTestResult save(String... items) {
		return put(coordinator, route, currentTag(), items(items));
	}

	@Test
	void aMerchandiserWithoutRouteHasAnEmptyOneThatCanBeSaved() {
		MvcTestResult result = get(coordinator, route);
		JsonNode empty = read(result);

		assertThat(empty.get("name").asString()).isEqualTo("Camila " + tag);
		assertThat(empty.get("agencyId").isNull()).isTrue();
		assertThat(empty.get("updatedAt").isNull()).isTrue();
		assertThat(empty.get("items")).isEmpty();
		assertThat(empty.get("workdays")).hasSize(6);
		assertThat(empty.get("workdays").get(0).get("startsAt").asString()).isEqualTo("07:30");
		assertThat(tagOf(result)).isNotBlank();
		// Mirar una ruta que no existe no la crea
		assertThat(jdbc.queryForObject("select count(*) from merchandising.base_route where merchandiser_user_id = ?",
				Long.class, merchandiser)).isZero();
	}

	@Test
	void theRouteIsSavedWithItsTimesAndWarnings() {
		UUID shop = customer("Tienda");
		UUID editor = staff("Ana", "Pérez", "marketing_coordinator");

		MvcTestResult saved = put(token(editor, "marketing_coordinator"), route, currentTag(), items(
				visit(1, 1, 1, 240, shop), lunch(2), """
						{"cycleWeek": 1, "dayOfWeek": 1, "position": 3, "type": "task", "durationMinutes": 220, "taskText": " Inventario "}""",
				visit(2, 6, 1, 60, shop)));

		JsonNode body = read(saved);
		assertThat(texts(body.get("items"), "startsAt")).containsExactly("07:30", "11:30", "13:30", "07:30");
		assertThat(body.get("items").get(0).get("customer").get("businessName").asString()).isEqualTo("Tienda " + tag);
		assertThat(body.get("items").get(0).get("customer").get("municipalityName").asString()).isEqualTo("Neiva, Huila");
		assertThat(body.get("items").get(1).has("customer")).isFalse();
		assertThat(body.get("items").get(2).get("taskText").asString()).isEqualTo("Inventario");
		assertThat(body.get("updatedByName").asString()).isEqualTo("Ana Pérez");

		JsonNode monday = body.get("days").get(0);
		assertThat(monday.get("visitMinutes").asInt()).isEqualTo(460);
		assertThat(monday.get("endsAt").asString()).isEqualTo("17:10");
		assertThat(texts(monday.get("warnings"), "code")).containsExactly("over_workday", "over_target");
		assertThat(monday.get("warnings").get(0).get("minutes").asInt()).isEqualTo(40);
		assertThat(texts(body.get("days").get(1).get("warnings"), "code")).containsExactly("under_target", "no_lunch");

		// Al volver a leerla es la misma, con el mismo ETag
		MvcTestResult again = get(admin, route);
		assertThat(read(again)).isEqualTo(body);
		assertThat(tagOf(again)).isEqualTo(tagOf(saved));
	}

	@Test
	void savingReplacesTheWholeRoute() {
		UUID shop = customer("Tienda");
		UUID bakery = customer("Panadería");
		assertThat(save(visit(1, 1, 1, 60, shop), visit(1, 1, 2, 60, bakery))).hasStatusOk();

		JsonNode swapped = read(save(visit(1, 1, 1, 60, bakery), visit(1, 1, 2, 60, shop)));
		assertThat(swapped.get("items").get(0).get("customer").get("customerId").asString()).isEqualTo(bakery.toString());

		assertThat(read(save()).get("items")).isEmpty();
	}

	@Test
	void theSecondPersonToSaveDoesNotOverwriteTheFirst() {
		UUID shop = customer("Tienda");
		String seen = currentTag();
		assertThat(put(coordinator, route, seen, items(visit(1, 1, 1, 60, shop)))).hasStatusOk();

		assertProblem(put(admin, route, seen, items()), HttpStatus.PRECONDITION_FAILED, "precondition_failed");
		assertProblem(put(admin, route, null, items()), HttpStatus.PRECONDITION_REQUIRED, "precondition_required");
		assertThat(read(get(admin, route)).get("items")).hasSize(1);
	}

	@Test
	void twoPeopleSavingTheFirstRouteAtOnceLeaveOnlyOne() throws Exception {
		UUID shop = customer("Tienda");
		String seen = currentTag();
		Callable<Integer> attempt = () -> put(coordinator, route, seen, items(visit(1, 1, 1, 60, shop))).getResponse()
			.getStatus();
		try (var pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> results = pool.invokeAll(List.of(attempt, attempt));
			assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(200, 412);
		}
	}

	@Test
	void aCustomerThatBecameInactiveStaysMarkedButCannotBeAdded() {
		UUID shop = customer("Tienda");
		UUID closed = customer("Cerrada");
		assertThat(save(visit(1, 1, 1, 60, shop))).hasStatusOk();
		deactivate(shop);
		deactivate(closed);

		JsonNode body = read(save(visit(1, 1, 1, 90, shop)));
		assertThat(body.get("items").get(0).get("customer").get("status").asString()).isEqualTo("inactive");
		assertThat(texts(body.get("days").get(0).get("warnings"), "code")).contains("inactive_customers");

		assertProblem(save(visit(1, 1, 1, 60, shop), visit(1, 1, 2, 60, closed)), HttpStatus.UNPROCESSABLE_CONTENT,
				"inactive_customer");
		assertProblem(save(visit(1, 1, 1, 60, UUID.randomUUID())), HttpStatus.UNPROCESSABLE_CONTENT,
				"customer_not_found");
		// Nada de lo rechazado quedó guardado
		assertThat(read(get(coordinator, route)).get("items")).hasSize(1);
	}

	@Test
	void aRouteThatBreaksARuleIsRejected() {
		UUID shop = customer("Tienda");

		assertProblem(save(lunch(1), lunch(2)), HttpStatus.UNPROCESSABLE_CONTENT, "invalid_route");
		assertProblem(save(visit(1, 1, 2, 60, shop)), HttpStatus.UNPROCESSABLE_CONTENT, "invalid_route");
		assertProblem(save(visit(1, 1, 1, 300, shop), visit(1, 1, 2, 300, shop), visit(1, 1, 3, 130, shop)),
				HttpStatus.UNPROCESSABLE_CONTENT, "invalid_route");
	}

	@Test
	void anItemOutOfTheFormatIsABadRequest() {
		UUID shop = customer("Tienda");

		for (String wrong : List.of(visit(3, 1, 1, 60, shop), visit(1, 7, 1, 60, shop), visit(1, 1, 31, 60, shop),
				visit(1, 1, 1, 65, shop), visit(1, 1, 1, 310, shop), """
						{"cycleWeek": 1, "dayOfWeek": 1, "position": 1, "type": "visit", "durationMinutes": 60}""", """
						{"cycleWeek": 1, "dayOfWeek": 1, "position": 1, "type": "task", "durationMinutes": 30, "taskText": "  "}""",
				"""
						{"cycleWeek": 1, "dayOfWeek": 1, "position": 1, "type": "task", "durationMinutes": 30, "taskText": "a\\u0000b"}""",
				"""
						{"cycleWeek": 1, "dayOfWeek": 1, "position": 1, "type": "nap", "durationMinutes": 30}""",
				"null")) {
			assertThat(save(wrong)).as(wrong).hasStatus(HttpStatus.BAD_REQUEST);
		}
		assertThat(put(coordinator, route, currentTag(), "{}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void onlyAnActiveMerchandiserHasARoute() {
		UUID advisor = staff("Pedro", tag, "sales_advisor");
		assertProblem(get(coordinator, "/merchandisers/" + advisor + "/base-route"), HttpStatus.NOT_FOUND,
				"merchandiser_not_found");
		assertProblem(put(coordinator, "/merchandisers/" + advisor + "/base-route", "\"0\"", items()),
				HttpStatus.NOT_FOUND, "merchandiser_not_found");

		// Si pierde el rol, su ruta se conserva y vuelve con él
		assertThat(save(visit(1, 1, 1, 60, customer("Tienda")))).hasStatusOk();
		jdbc.update("delete from security.user_role where app_user_id = ?", merchandiser);
		assertThat(get(coordinator, route)).hasStatus(HttpStatus.NOT_FOUND);
		jdbc.update("""
				insert into security.user_role (app_user_id, role_id)
				select ?, role_id from security.role where code = 'merchandiser'""", merchandiser);
		assertThat(read(get(coordinator, route)).get("items")).hasSize(1);
	}

	@Test
	void theListShowsEachMerchandiserWithTheSummaryOfItsRoute() {
		UUID other = merchandiser("Bruno");
		int agency = jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id, is_active)
				values (?, (select min(municipality_id) from locations.municipality), true) returning agency_id""",
				Integer.class, "Agencia Ficticia " + tag);
		jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", other, agency);
		UUID shop = customer("Tienda");
		assertThat(save(visit(1, 1, 1, 60, shop), visit(1, 2, 1, 60, shop), visit(2, 1, 1, 60, shop))).hasStatusOk();
		deactivate(shop);

		List<JsonNode> mine = read(get(coordinator, "/merchandisers")).get("items")
			.valueStream()
			.filter(item -> item.get("name").asString().endsWith(tag))
			.toList();
		assertThat(mine).extracting(item -> item.get("name").asString()).containsExactly("Bruno " + tag, "Camila " + tag);
		assertThat(mine.get(0).get("hasRoute").asBoolean()).isFalse();
		assertThat(mine.get(0).get("agencyId").asInt()).isEqualTo(agency);
		assertThat(mine.get(1).get("hasRoute").asBoolean()).isTrue();
		assertThat(mine.get(1).get("visitsByWeek").get("week1").asInt()).isEqualTo(2);
		assertThat(mine.get(1).get("visitsByWeek").get("week2").asInt()).isEqualTo(1);
		assertThat(mine.get(1).get("inactiveCustomers").asInt()).isEqualTo(1);

		List<String> ofAgency = texts(read(get(coordinator, "/merchandisers?agencyId=" + agency)).get("items"), "name");
		assertThat(ofAgency).containsExactly("Bruno " + tag);
	}

	@Test
	void theSearchOnlyOffersCustomersThatCanBeVisitedAndNoContactData() {
		UUID shop = customer("Tienda Doña Ángela");
		UUID closed = customer("Tienda Cerrada");
		deactivate(closed);
		assertThat(save(visit(1, 1, 1, 60, shop))).hasStatusOk();

		JsonNode found = read(get(coordinator, "/customers?q=dona angela " + tag));
		assertThat(found.get("items")).hasSize(1);
		JsonNode option = found.get("items").get(0);
		assertThat(option.get("status").asString()).isEqualTo("active");
		assertThat(option.get("inRoutesOf").get(0).get("userId").asString()).isEqualTo(merchandiser.toString());
		assertThat(option.has("phone") || option.has("email") || option.has("taxId") || option.has("falseOrders"))
			.isFalse();

		assertThat(read(get(coordinator, "/customers?q=" + tag)).get("page").get("totalElements").asInt()).isEqualTo(1);
		assertThat(read(get(coordinator, "/customers?municipalityId=1&q=" + tag)).get("items")).isEmpty();
		assertThat(get(coordinator, "/customers?size=101")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get(coordinator, "/customers?q=" + "x".repeat(101))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void aCustomerWithItsBranchDisabledIsNotOffered() {
		UUID shop = customer("Tienda");
		disableBranch(shop);

		assertThat(read(get(coordinator, "/customers?q=" + tag)).get("items")).isEmpty();
		assertProblem(save(visit(1, 1, 1, 60, shop)), HttpStatus.UNPROCESSABLE_CONTENT, "inactive_customer");
	}

	@Test
	void onlyTheCoordinatorAndTheAdminEnter() {
		for (String role : List.of("sales_advisor", "merchandiser", "billing", "customer")) {
			String other = token(role);
			assertThat(get(other, route)).as(role).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(put(other, route, "\"0\"", items())).as(role).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(get(other, "/merchandisers")).as(role).hasStatus(HttpStatus.FORBIDDEN);
			assertThat(get(other, "/customers")).as(role).hasStatus(HttpStatus.FORBIDDEN);
		}
		assertThat(mvc.get().uri(BASE + route).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

}
