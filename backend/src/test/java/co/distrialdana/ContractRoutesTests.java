package co.distrialdana;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * TD-003: las rutas del código y las de los contratos de 07-api son las mismas. Junto con la validación de cada
 * respuesta (TD-002), si se agrega una ruta sin contrato, o un contrato pide una ruta que no existe, esto falla.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
class ContractRoutesTests {

	/**
	 * Operaciones de los contratos que todavía no tienen código, con la razón. Al construir una, se borra de aquí.
	 */
	private static final String NOTICES_PANEL = "v0.2: el panel de avisos del administrador (/panel/avisos, HU-NOT-001)";

	private static final String ABUSE = "v0.2: incidencias y suspensión de reservas (HU-CUS-003)";


	private static final String ERP_LATER = "Otras tajadas de HU-ERP-001: ventas y aviso de datos viejos en v0.4; webhooks solo si el ERP los tiene (Q-030)";

	private static final String QUOTES = "v0.2: las cotizaciones y su chat (HU-QUO-002 a 008)";

	private static final String QUOTE_SETTINGS = "v0.2: el horario laboral de los plazos (HU-QUO-013 a 015)";

	private static final String ORDERS = "v0.6: el ciclo del pedido (HU-QUO-009 a 012)";

	private static final String PAYMENTS = "Formas de pago y pago en línea: después de las cotizaciones";

	private static final Map<String, String> NOT_BUILT_YET = Map.ofEntries(
			Map.entry("POST /api/v1/quotes/carts/me/submit", QUOTES),
			Map.entry("GET /api/v1/quotes/quotes", QUOTES),
			Map.entry("GET /api/v1/quotes/quotes/{}", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/take", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/price", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/cancel", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/return-to-cart", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/confirm", QUOTES),
			Map.entry("GET /api/v1/quotes/quotes/{}/messages", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/messages", QUOTES),
			Map.entry("POST /api/v1/quotes/quotes/{}/messages/read", QUOTES),
			Map.entry("GET /api/v1/quotes/orders", ORDERS),
			Map.entry("GET /api/v1/quotes/orders/{}", ORDERS),
			Map.entry("POST /api/v1/quotes/orders/{}/status", ORDERS),
			Map.entry("POST /api/v1/quotes/orders/{}/delivery-rejection", ORDERS),
			Map.entry("POST /api/v1/quotes/orders/{}/delivery-address/confirm", ORDERS),
			Map.entry("POST /api/v1/quotes/orders/{}/cancellation-requests", ORDERS),
			Map.entry("POST /api/v1/quotes/orders/{}/cancellation-requests/{}/decide", ORDERS),
			Map.entry("POST /api/v1/quotes/orders/{}/payments", PAYMENTS),
			Map.entry("POST /api/v1/quotes/payments/webhooks/{}", PAYMENTS),
			Map.entry("GET /api/v1/quotes/payment-methods", PAYMENTS),
			Map.entry("GET /api/v1/quotes/business-hours", QUOTE_SETTINGS),
			Map.entry("PUT /api/v1/quotes/business-hours", QUOTE_SETTINGS),
			Map.entry("GET /api/v1/quotes/non-working-days", QUOTE_SETTINGS),
			Map.entry("POST /api/v1/quotes/non-working-days", QUOTE_SETTINGS),
			Map.entry("GET /api/v1/erp/imports/latest", ERP_LATER),
			Map.entry("GET /api/v1/erp/sales", ERP_LATER),
			Map.entry("POST /api/v1/erp/webhooks", ERP_LATER),
			Map.entry("GET /api/v1/customers/customers/{}/incidents", ABUSE),
			Map.entry("GET /api/v1/customers/customers/{}/reservation-suspensions", ABUSE),
			Map.entry("POST /api/v1/customers/customers/{}/reservation-suspensions/lift", ABUSE),
			Map.entry("GET /api/v1/notifications/types", NOTICES_PANEL),
			Map.entry("PATCH /api/v1/notifications/types/{}", NOTICES_PANEL),
			Map.entry("GET /api/v1/notifications/types/{}/templates/{}", NOTICES_PANEL),
			Map.entry("PUT /api/v1/notifications/types/{}/templates/{}", NOTICES_PANEL),
			Map.entry("GET /api/v1/notifications/email-deliveries", NOTICES_PANEL));

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping mappings;

	@Test
	void theCodeAndTheContractsHaveTheSameRoutes() {
		Map<String, ContractValidator> contracts = ContractValidationConfiguration.all();
		Set<String> inContracts = new TreeSet<>();
		contracts.values().forEach(contract -> inContracts.addAll(contract.operations()));

		Set<String> inCode = new TreeSet<>();
		mappings.getHandlerMethods().keySet().forEach(info -> routes(info).forEach(route -> {
			if (contracts.keySet().stream().anyMatch(prefix -> route.contains(" " + prefix + "/") || route.endsWith(" " + prefix))) {
				inCode.add(route);
			}
		}));

		Set<String> withoutContract = new TreeSet<>(inCode);
		withoutContract.removeAll(inContracts);
		Set<String> withoutCode = new TreeSet<>(inContracts);
		withoutCode.removeAll(inCode);
		withoutCode.removeAll(NOT_BUILT_YET.keySet());
		Set<String> builtButListed = new TreeSet<>(NOT_BUILT_YET.keySet());
		builtButListed.retainAll(inCode);

		assertThat(withoutContract).as("Rutas del código que no están en su contrato").isEmpty();
		assertThat(withoutCode).as("Operaciones del contrato sin código (o agrégalas a NOT_BUILT_YET con la razón)")
			.isEmpty();
		assertThat(builtButListed).as("Ya tienen código: bórralas de NOT_BUILT_YET").isEmpty();
	}

	private static Set<String> routes(RequestMappingInfo info) {
		Set<String> routes = new TreeSet<>();
		var methods = info.getMethodsCondition().getMethods();
		for (String pattern : info.getPathPatternsCondition().getPatternValues()) {
			if (methods.isEmpty()) {
				routes.add("ANY " + ContractValidator.normalize(pattern));
			}
			methods.forEach(method -> routes.add(method.name() + " " + ContractValidator.normalize(pattern)));
		}
		return routes;
	}

}
