package co.distrialdana;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * La pasarela de prueba de verdad (CapySoft Payment Sandbox, ADR-007) con su base, para las pruebas de pagos. Les
 * avisa al backend de la prueba, que escucha en {@link #PORT}: la prueba que la use arranca en ese puerto, con
 * {@code server.port} en un {@code @DynamicPropertySource} (aquí llegaría tarde para el servidor).
 */
@TestConfiguration(proxyBeanMethods = false)
public class PaymentSandboxConfiguration {

	/** Inventados, solo para la pasarela de las pruebas. */
	public static final String KEY = "pruebas-llave-de-la-pasarela";

	public static final String SECRET = "pruebas-secreto-de-los-avisos";

	/** El puerto del backend en estas pruebas: la pasarela le manda los avisos ahí. */
	public static final int PORT = freePort();

	private static final String WEBHOOKS = "/api/v1/quotes/payments/webhooks/capysoft_sandbox";

	@Bean
	Network paymentSandboxNetwork() {
		return Network.newNetwork();
	}

	@Bean
	GenericContainer<?> paymentSandboxDatabase(Network paymentSandboxNetwork) {
		return new GenericContainer<>(DockerImageName.parse("postgres:17-alpine"))
			.withNetwork(paymentSandboxNetwork)
			.withNetworkAliases("payment-sandbox-db")
			.withEnv("POSTGRES_DB", "fake_gateway_db")
			.withEnv("POSTGRES_USER", "postgres")
			.withEnv("POSTGRES_PASSWORD", "postgres")
			.waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2));
	}

	@Bean
	GenericContainer<?> paymentSandbox(Network paymentSandboxNetwork, GenericContainer<?> paymentSandboxDatabase) {
		paymentSandboxDatabase.start();
		Testcontainers.exposeHostPorts(PORT);
		return new GenericContainer<>(DockerImageName.parse("ghcr.io/lozano2303/capysoft-payment-sandbox:1.2"))
			.withNetwork(paymentSandboxNetwork)
			.dependsOn(paymentSandboxDatabase)
			.withEnv("POSTGRES_HOST", "payment-sandbox-db")
			.withEnv("POSTGRES_PORT", "5432")
			.withEnv("POSTGRES_DB", "fake_gateway_db")
			.withEnv("POSTGRES_USER", "postgres")
			.withEnv("POSTGRES_PASSWORD", "postgres")
			.withEnv("ADMIN_API_KEY", KEY)
			.withEnv("WEBHOOK_SECRET", SECRET)
			.withEnv("PAYMENT_CALLBACK_URL", "http://host.testcontainers.internal:" + PORT + WEBHOOKS)
			.withEnv("WEBHOOK_DISPATCH_INTERVAL_MS", "200")
			.withEnv("WEBHOOK_RETRY_BACKOFF_MS", "500,1000,2000")
			.withExposedPorts(4001)
			.waitingFor(Wait.forHttp("/pay.html").forPort(4001).forStatusCode(200));
	}

	@Bean
	DynamicPropertyRegistrar paymentSandboxProperties(GenericContainer<?> paymentSandbox) {
		return registry -> {
			registry.add("distrialdana.payments.sandbox.url", () -> url(paymentSandbox));
			registry.add("distrialdana.payments.sandbox.public-url", () -> "http://pasarela.example.test");
			registry.add("distrialdana.payments.sandbox.key", () -> KEY);
			registry.add("distrialdana.payments.webhook-secret", () -> SECRET);
		};
	}

	public static String url(GenericContainer<?> paymentSandbox) {
		return "http://" + paymentSandbox.getHost() + ":" + paymentSandbox.getMappedPort(4001);
	}

	private static int freePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
