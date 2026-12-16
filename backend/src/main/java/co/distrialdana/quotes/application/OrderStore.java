package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Delivery;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.PaymentMethod;
import co.distrialdana.quotes.domain.Quote;

/** Los pedidos guardados. Quien llama revisa de quién es cada uno. */
@SecondaryPort
public interface OrderStore {

	/** El pedido de una cotización, para mostrarlo con ella. */
	record OrderRef(UUID orderId, String number) {
	}

	/** Una forma de pago activa. */
	record Method(PaymentMethod method, String name, boolean online) {
	}

	/**
	 * Lo crea confirmado con los montos de la cotización, con el siguiente número del año, y anota el primer estado.
	 */
	Order create(Quote quote, UUID confirmedBy, PaymentMethod method, Delivery delivery, int year, Instant now);

	Optional<Order> find(UUID orderId);

	/** Bloqueado hasta que termine la transacción. */
	Optional<Order> lock(UUID orderId);

	/** Los pedidos de esas cotizaciones; las que no tienen no salen. */
	Map<UUID, OrderRef> ofQuotes(Collection<UUID> quoteIds);

	/** El asesor confirma la otra dirección. */
	void confirmDelivery(UUID orderId, UUID advisorId, Instant now);

	/** Las activas, en el orden en que se muestran. */
	List<Method> activeMethods();

}
