package co.distrialdana.quotes.api;

import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.realtime.RealtimeDestination;
import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;
import co.distrialdana.realtime.Subscriber;

/**
 * El carrito cambió en otra pestaña o equipo (07-api/realtime.md, {@code cart_changed}). Lleva la versión y no el
 * carrito: la web lo vuelve a pedir si la suya es más vieja.
 */
@Component
@Profile("realtime")
class LiveCart implements RealtimeRoute, RealtimeDestination {

	static final String TYPE = "cart_changed";

	private static final String QUEUE = "/queue/cart";

	/** Cada quien recibe solo lo suyo, así que cualquiera con sesión se puede suscribir. */
	@Override
	public boolean accepts(String destination, Subscriber subscriber) {
		return destination.equals("/user" + QUEUE);
	}

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
		messenger.toUser(UUID.fromString(ids.get("userId")), QUEUE, TYPE,
				Map.of("version", Long.parseLong(ids.get("version"))));
	}

}
