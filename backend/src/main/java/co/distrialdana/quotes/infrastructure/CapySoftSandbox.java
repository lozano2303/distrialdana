package co.distrialdana.quotes.infrastructure;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import co.distrialdana.quotes.application.PaymentGateway;

/**
 * CapySoft Payment Sandbox, la pasarela de prueba (ADR-007, 10-devops/environments.md). Crea por la API pública y
 * cancela por la administrativa, con la llave. Cada llamada espera 3 s para conectar y 5 s para la respuesta.
 */
@Component
class CapySoftSandbox implements PaymentGateway {

	/** Lo que manda y recibe la pasarela; se le aceptan campos de más. */
	private record Created(String paymentId, String status) {
	}

	private final RestClient http;

	private final String publicUrl;

	private final String key;

	CapySoftSandbox(@Value("${distrialdana.payments.sandbox.url}") String url,
			@Value("${distrialdana.payments.sandbox.public-url}") String publicUrl,
			@Value("${distrialdana.payments.sandbox.key}") String key) {
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
		requests.setReadTimeout(Duration.ofSeconds(5));
		this.http = RestClient.builder().baseUrl(url).requestFactory(requests).build();
		this.publicUrl = publicUrl;
		this.key = key;
	}

	@Override
	public String name() {
		return "capysoft_sandbox";
	}

	@Override
	public Started start(UUID orderId, BigDecimal amount) {
		try {
			Created created = http.post()
				.uri("/public/payments")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("externalReference", orderId.toString(), "amount", amount, "currency", "COP",
						"paymentMethod", "PSE"))
				.retrieve()
				.body(Created.class);
			if (created == null || created.paymentId() == null) {
				throw new Unavailable("La pasarela no devolvió el pago", null);
			}
			return new Started(created.paymentId(),
					publicUrl + "/pay.html?id=" + URLEncoder.encode(created.paymentId(), StandardCharsets.UTF_8), "PSE");
		}
		catch (RestClientException e) {
			throw new Unavailable("No se pudo crear el pago", e);
		}
	}

	@Override
	public String cancel(String reference) {
		try {
			http.post()
				.uri("/admin/payments/{id}/cancel", reference)
				.header("X-Api-Key", key)
				.retrieve()
				.toBodilessEntity();
			return "CANCELLED";
		}
		catch (HttpClientErrorException e) {
			// Ya no estaba pendiente: lo que tenga ahora decide si se puede abrir otro
			if (e.getStatusCode() == HttpStatus.BAD_REQUEST || e.getStatusCode() == HttpStatus.CONFLICT) {
				return statusOf(reference);
			}
			throw new Unavailable("No se pudo cancelar el pago " + reference, e);
		}
		catch (RestClientException e) {
			throw new Unavailable("No se pudo cancelar el pago " + reference, e);
		}
	}

	private String statusOf(String reference) {
		try {
			Created payment = http.get().uri("/public/payments/{id}", reference).retrieve().body(Created.class);
			return payment == null ? null : payment.status();
		}
		catch (RestClientException e) {
			throw new Unavailable("No se pudo consultar el pago " + reference, e);
		}
	}

}
