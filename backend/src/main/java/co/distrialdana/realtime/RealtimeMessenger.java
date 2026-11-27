package co.distrialdana.realtime;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Envía mensajes a las conexiones abiertas, con la forma de 07-api/realtime.md:
 * {@code {"type": …, "occurredAt": …, "data": …}}. Solo existe en el proceso de tiempo real.
 */
@Component
@Profile("realtime")
public class RealtimeMessenger {

	private final SimpMessagingTemplate template;

	private final Clock clock;

	RealtimeMessenger(SimpMessagingTemplate template, Clock clock) {
		this.template = template;
		this.clock = clock;
	}

	/**
	 * A las conexiones de una persona.
	 * @param destination el destino personal sin el prefijo /user, por ejemplo {@code /queue/notifications}
	 */
	public void toUser(UUID userId, String destination, String type, Object data) {
		template.convertAndSendToUser(userId.toString(), destination, envelope(type, data));
	}

	Map<String, Object> envelope(String type, Object data) {
		Map<String, Object> message = new LinkedHashMap<>();
		message.put("type", type);
		message.put("occurredAt", clock.instant().toString());
		message.put("data", data);
		return message;
	}

}
