package co.distrialdana.quotes.application;

import java.math.BigDecimal;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** La pasarela de pagos: en pruebas, CapySoft Payment Sandbox (ADR-007). */
@SecondaryPort
public interface PaymentGateway {

	/** Como se guarda en order_payment.gateway y como llega en la ruta de sus avisos. */
	String name();

	/**
	 * Crea el pago del pedido por PSE, en pesos.
	 *
	 * @throws Unavailable si la pasarela no responde o responde con error
	 */
	Started start(UUID orderId, BigDecimal amount);

	/**
	 * Cancela un intento pendiente.
	 *
	 * @return cómo quedó en la pasarela: CANCELLED si se canceló, o el estado que ya tenía
	 * @throws Unavailable si la pasarela no responde
	 */
	String cancel(String reference);

	/**
	 * @param reference el paymentId que da la pasarela
	 * @param redirectUrl la página de pago que abre el navegador
	 * @param method el método en la pasarela, por ejemplo PSE
	 */
	record Started(String reference, String redirectUrl, String method) {
	}

	/** La pasarela no respondió o respondió con error. */
	class Unavailable extends RuntimeException {

		public Unavailable(String message, Throwable cause) {
			super(message, cause);
		}

	}

}
