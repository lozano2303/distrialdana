package co.distrialdana.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.locations.service.TerritoryService;
import co.distrialdana.platform.ApiException;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;

/**
 * TD-017: la aplicación entrega todas las trazas y marca las que fallan. Alloy se queda con el 10 % y con todas las
 * que tienen {@code outcome=SERVER_ERROR} (infra/alloy/config.alloy).
 */
@Import({ TestcontainersConfiguration.class, TracingTests.ExporterConfig.class })
// Simula un 503 que el contrato de ubicaciones no tiene: aquí no se valida contra el contrato (TD-002)
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.test.contract-validation=false" })
@AutoConfigureMockMvc
@AutoConfigureTracing
class TracingTests {

	private static final AttributeKey<String> OUTCOME = AttributeKey.stringKey("outcome");

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private InMemorySpanExporter exporter;

	@Autowired
	private SdkTracerProvider tracerProvider;

	@MockitoBean
	private TerritoryService territory;

	@BeforeEach
	void setUp() {
		exporter.reset();
	}

	@Test
	void everyRequestIsTracedSoAlloyCanSample() {
		given(territory.departments()).willReturn(List.of());

		for (int i = 0; i < 20; i++) {
			assertThat(mvc.get().uri("/api/v1/locations/departments")).hasStatusOk();
		}

		assertThat(serverSpans()).hasSize(20).allSatisfy(span -> assertThat(span.getAttributes().get(OUTCOME))
			.isEqualTo("SUCCESS"));
	}

	@Test
	void anUnexpectedErrorIsMarkedAsServerError() {
		given(territory.departments()).willThrow(new IllegalStateException("falla de prueba"));

		assertThat(mvc.get().uri("/api/v1/locations/departments")).hasFailed();

		assertThat(serverSpans()).singleElement()
			.satisfies(span -> assertThat(span.getAttributes().get(OUTCOME)).isEqualTo("SERVER_ERROR"));
	}

	@Test
	void aHandled5xxIsMarkedAsServerError() {
		// Un 503 que arma el manejador de errores, como cuando un servicio externo no responde
		given(territory.departments()).willThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
				"test_unavailable", "No disponible", "Falla de prueba."));

		assertThat(mvc.get().uri("/api/v1/locations/departments")).hasStatus(503);

		assertThat(serverSpans()).singleElement()
			.satisfies(span -> assertThat(span.getAttributes().get(OUTCOME)).isEqualTo("SERVER_ERROR"));
	}

	@Test
	void a4xxIsNotAFailure() {
		assertThat(mvc.get().uri("/api/v1/me")).hasStatus(401);

		assertThat(serverSpans()).singleElement()
			.satisfies(span -> assertThat(span.getAttributes().get(OUTCOME)).isEqualTo("CLIENT_ERROR"));
	}

	private List<SpanData> serverSpans() {
		// Las trazas salen por lotes: se fuerza el envío antes de mirar
		tracerProvider.forceFlush().join(5, TimeUnit.SECONDS);
		return exporter.getFinishedSpanItems()
			.stream()
			.filter(span -> span.getKind() == SpanKind.SERVER)
			.toList();
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ExporterConfig {

		@Bean
		InMemorySpanExporter inMemorySpanExporter() {
			return InMemorySpanExporter.create();
		}

	}

}
