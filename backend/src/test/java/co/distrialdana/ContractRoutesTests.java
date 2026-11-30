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

	private static final String CATALOG_PANEL = "v0.1: el panel del catálogo (/panel/catalogo, HU-STO-001)";

	private static final Map<String, String> NOT_BUILT_YET = Map.ofEntries(
			Map.entry("POST /api/v1/security/auth/reauthenticate", "v0.3: firmar órdenes de compra (ADR-015)"),
			Map.entry("GET /api/v1/notifications/types", NOTICES_PANEL),
			Map.entry("PATCH /api/v1/notifications/types/{}", NOTICES_PANEL),
			Map.entry("GET /api/v1/notifications/types/{}/templates/{}", NOTICES_PANEL),
			Map.entry("PUT /api/v1/notifications/types/{}/templates/{}", NOTICES_PANEL),
			Map.entry("GET /api/v1/notifications/email-deliveries", NOTICES_PANEL),
			Map.entry("POST /api/v1/catalog/partners", CATALOG_PANEL),
			Map.entry("POST /api/v1/catalog/partners/{}/brands", CATALOG_PANEL),
			Map.entry("POST /api/v1/catalog/products", CATALOG_PANEL),
			Map.entry("PATCH /api/v1/catalog/products/{}", CATALOG_PANEL),
			Map.entry("POST /api/v1/catalog/products/{}/deactivate", CATALOG_PANEL),
			Map.entry("POST /api/v1/catalog/products/{}/images", CATALOG_PANEL),
			Map.entry("DELETE /api/v1/catalog/products/{}/images/{}", CATALOG_PANEL),
			Map.entry("GET /api/v1/catalog/offline/changes", "v0.4: el catálogo sin internet de la app de campo (ADR-009)"));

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
