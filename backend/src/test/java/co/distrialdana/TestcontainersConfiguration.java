package co.distrialdana;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

// Pública para que la usen las pruebas de cada módulo. Trae la validación contra los contratos (TD-002)
@TestConfiguration(proxyBeanMethods = false)
@Import({ ContractValidationConfiguration.class, co.distrialdana.security.TestSessions.class })
public class TestcontainersConfiguration {

	// Llaves inventadas, solo para el RustFS de las pruebas
	static final String STORAGE_ACCESS_KEY = "pruebas-access";

	static final String STORAGE_SECRET_KEY = "pruebas-secret-solo-local";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:18"));
	}

	/** El mismo RustFS que en local y en el VPS (ADR-011). */
	@Bean
	GenericContainer<?> rustfsContainer() {
		return new GenericContainer<>(DockerImageName.parse("rustfs/rustfs:1.0.5"))
			.withEnv("RUSTFS_ACCESS_KEY", STORAGE_ACCESS_KEY)
			.withEnv("RUSTFS_SECRET_KEY", STORAGE_SECRET_KEY)
			.withExposedPorts(9000)
			.waitingFor(Wait.forHttp("/health").forPort(9000).forStatusCode(200));
	}

	@Bean
	DynamicPropertyRegistrar rustfsProperties(GenericContainer<?> rustfsContainer) {
		return registry -> {
			registry.add("distrialdana.storage.endpoint", () -> endpoint(rustfsContainer));
			registry.add("distrialdana.storage.signed-url-endpoint", () -> endpoint(rustfsContainer));
			registry.add("distrialdana.storage.public-url", () -> endpoint(rustfsContainer) + "/distrialdana-public");
			registry.add("distrialdana.storage.access-key", () -> STORAGE_ACCESS_KEY);
			registry.add("distrialdana.storage.secret-key", () -> STORAGE_SECRET_KEY);
		};
	}

	private static String endpoint(GenericContainer<?> rustfs) {
		return "http://" + rustfs.getHost() + ":" + rustfs.getMappedPort(9000);
	}

}
