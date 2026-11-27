package co.distrialdana.realtime.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reparte cada aviso del canal {@code realtime} a la ruta de su tipo. Un tipo sin ruta se ignora: puede venir de una
 * versión más nueva de la API mientras este proceso se actualiza.
 */
@Component
@Profile("realtime")
class RealtimeDispatcher {

	private static final Logger log = LoggerFactory.getLogger(RealtimeDispatcher.class);

	private static final TypeReference<Map<String, String>> MESSAGE = new TypeReference<>() {
	};

	private final Map<String, RealtimeRoute> routes;

	private final RealtimeMessenger messenger;

	private final JsonMapper json;

	RealtimeDispatcher(List<RealtimeRoute> routes, RealtimeMessenger messenger, JsonMapper json) {
		this.routes = routes.stream().collect(Collectors.toUnmodifiableMap(RealtimeRoute::type, Function.identity()));
		this.messenger = messenger;
		this.json = json;
	}

	void dispatch(String payload) {
		Map<String, String> ids;
		try {
			ids = new HashMap<>(json.readValue(payload, MESSAGE));
		}
		catch (JacksonException ex) {
			log.warn("Aviso de tiempo real que no es JSON válido; se ignora");
			return;
		}
		String type = ids.remove("type");
		RealtimeRoute route = type == null ? null : routes.get(type);
		if (route == null) {
			log.debug("Aviso de tiempo real sin ruta: {}", type);
			return;
		}
		try {
			route.deliver(Map.copyOf(ids), messenger);
		}
		catch (RuntimeException ex) {
			// Una ruta que falla no tumba el listener: el dato sigue guardado y la web lo pide por REST
			log.warn("No se pudo entregar el aviso de tiempo real {}: {}", type, ex.toString());
		}
	}

}
