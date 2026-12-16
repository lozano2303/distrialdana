package co.distrialdana.quotes.api;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.application.OrderPayments;
import co.distrialdana.quotes.application.PaymentGateway;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pagar un pedido por transferencia y recibir los avisos de la pasarela (07-api/contracts/07-quotes.yaml,
 * 12-ux-ui/quote-confirm.md#cómo-se-confirma-y-se-cobra-sin-equivocarse).
 */
@RestController
class PaymentsController {

	private final OrderPayments payments;

	private final JsonMapper json;

	private final String gatewayName;

	/** Vacío: ningún aviso pasa la firma. */
	private final byte[] secret;

	PaymentsController(OrderPayments payments, JsonMapper json, PaymentGateway gateway,
			@Value("${distrialdana.payments.webhook-secret}") String secret) {
		this.payments = payments;
		this.json = json;
		this.gatewayName = gateway.name();
		this.secret = secret.getBytes(StandardCharsets.UTF_8);
	}

	record StartedBody(String paymentId, String redirectUrl) {
	}

	/** El aviso como lo manda la pasarela; se le aceptan campos de más. */
	record WebhookBody(String eventId, String event, String paymentId, Integer sequence, String status,
			BigDecimal amount, String currency, String timestamp) {
	}

	@PostMapping(OrdersController.ORDERS + "/{orderId}/payments")
	@PreAuthorize("hasRole('customer')")
	ResponseEntity<StartedBody> pay(Authentication auth, @PathVariable UUID orderId) {
		PaymentGateway.Started started = payments.pay(QuotesController.userId(auth), orderId);
		return ResponseEntity.status(HttpStatus.CREATED).body(new StartedBody(started.reference(), started.redirectUrl()));
	}

	/** La firma se revisa sobre el cuerpo crudo, antes de leerlo. */
	@PostMapping("/api/v1/quotes/payments/webhooks/{gateway}")
	ResponseEntity<Void> webhook(@PathVariable String gateway, @RequestHeader("X-Signature") String signature,
			@RequestBody String body) {
		if (!gatewayName.equals(gateway)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not_found", "No encontrado", "No conocemos esa pasarela.");
		}
		if (!signed(body, signature)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_signature", "Firma inválida",
					"El aviso no trae la firma de la pasarela.");
		}
		payments.receive(notice(body));
		return ResponseEntity.noContent().build();
	}

	private OrderPayments.Notice notice(String body) {
		WebhookBody notice;
		try {
			notice = json.readValue(body, WebhookBody.class);
		}
		catch (JacksonException e) {
			throw invalid();
		}
		if (notice.eventId() == null || notice.paymentId() == null || notice.sequence() == null
				|| notice.status() == null || notice.amount() == null) {
			throw invalid();
		}
		return new OrderPayments.Notice(notice.eventId(), notice.event(), notice.paymentId(), notice.sequence(),
				notice.status(), notice.amount());
	}

	/** HMAC-SHA256 del cuerpo en hexadecimal, comparado en tiempo constante. */
	private boolean signed(String body, String signature) {
		if (secret.length == 0) {
			return false;
		}
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			byte[] expected = HexFormat.of()
				.formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)))
				.getBytes(StandardCharsets.US_ASCII);
			return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static ApiException invalid() {
		return new ApiException(HttpStatus.BAD_REQUEST, "invalid_webhook", "Aviso inválido",
				"El cuerpo no es un aviso de la pasarela.");
	}

}
