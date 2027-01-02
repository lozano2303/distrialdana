package co.distrialdana;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * TD-002: cada respuesta de las pruebas con MockMvc se valida contra el contrato de su módulo (07-api/contracts de
 * distrialdana-docs). Si el código cambia una respuesta sin cambiar el contrato, la prueba falla.
 *
 * <p>
 * Solo se validan las respuestas: muchas pruebas mandan peticiones inválidas a propósito para revisar los 400. Una
 * prueba que simula una respuesta que el contrato no tiene la apaga con
 * {@code distrialdana.test.contract-validation=false}.
 *
 * <p>
 * Dónde están los docs: la variable DISTRIALDANA_DOCS, o la carpeta vecina del monorepo (../distrialdana-docs), igual
 * que packages/api-client.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ContractValidationConfiguration {

	/** Prefijo de la ruta → contrato. Se agrega una línea por cada módulo nuevo. */
	static final Map<String, String> CONTRACTS = contracts();

	private static final Map<String, ContractValidator> VALIDATORS = new ConcurrentHashMap<>();

	private static Map<String, String> contracts() {
		Map<String, String> contracts = new LinkedHashMap<>();
		contracts.put("/api/v1/security", "01-security.yaml");
		contracts.put("/api/v1/files", "02-storage.yaml");
		contracts.put("/api/v1/notifications", "03-notifications.yaml");
		contracts.put("/api/v1/locations", "04-locations.yaml");
		contracts.put("/api/v1/catalog", "05-catalog.yaml");
		contracts.put("/api/v1/customers", "06-customers.yaml");
		contracts.put("/api/v1/quotes", "07-quotes.yaml");
		contracts.put("/api/v1/merchandising", "08-merchandising.yaml");
		contracts.put("/api/v1/erp", "11-erp-integration.yaml");
		return contracts;
	}

	@Bean
	MockMvcBuilderCustomizer contractValidation(Environment environment) {
		boolean enabled = environment.getProperty("distrialdana.test.contract-validation", Boolean.class, true);
		return builder -> builder.alwaysExpect(result -> {
			if (!enabled) {
				return;
			}
			String uri = result.getRequest().getRequestURI();
			Optional<ContractValidator> validator = validatorFor(uri);
			if (validator.isEmpty()) {
				return;
			}
			MockHttpServletResponse response = result.getResponse();
			validator.get()
				.check(result.getRequest().getMethod(), uri, response.getStatus(), response.getContentType(),
						response.getContentAsString(StandardCharsets.UTF_8))
				.ifPresent(problem -> {
					throw new AssertionError("La respuesta no cumple el contrato (TD-002): " + problem);
				});
		});
	}

	/** Los validadores de todos los contratos con código, por prefijo. */
	static Map<String, ContractValidator> all() {
		Map<String, ContractValidator> all = new LinkedHashMap<>();
		CONTRACTS.keySet().forEach(prefix -> all.put(prefix, validatorFor(prefix).orElseThrow()));
		return all;
	}

	/** El validador del contrato que cubre esa ruta; vacío para lo que no es de la API (actuator, /ws, /error). */
	static Optional<ContractValidator> validatorFor(String uri) {
		return CONTRACTS.keySet()
			.stream()
			.filter(prefix -> uri.equals(prefix) || uri.startsWith(prefix + "/"))
			.findFirst()
			.map(prefix -> VALIDATORS.computeIfAbsent(prefix,
					p -> new ContractValidator(contractsDir().resolve(CONTRACTS.get(p)), p)));
	}

	/** La carpeta 07-api/contracts del repo de docs. */
	public static Path contractsDir() {
		String configured = System.getenv("DISTRIALDANA_DOCS");
		Path docs = configured != null && !configured.isBlank() ? Path.of(configured)
				: Path.of("..", "..", "distrialdana-docs");
		Path contracts = docs.resolve("07-api/contracts").toAbsolutePath().normalize();
		if (!Files.isDirectory(contracts)) {
			throw new IllegalStateException("No encuentro los contratos en " + contracts
					+ ". Clona distrialdana-docs al lado del monorepo o define DISTRIALDANA_DOCS.");
		}
		return contracts;
	}

}
