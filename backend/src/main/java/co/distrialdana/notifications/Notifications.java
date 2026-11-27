package co.distrialdana.notifications;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import co.distrialdana.notifications.service.NotificationService;

/**
 * Avisos para los demás módulos. Lo normal es publicar un evento y que este módulo lo convierta en aviso (ADR-002);
 * esta API es para cuando no hay evento.
 */
@Service
public class Notifications {

	private final NotificationService notifications;

	Notifications(NotificationService notifications) {
		this.notifications = notifications;
	}

	/**
	 * Un aviso para una persona, armado con la plantilla de su tipo.
	 *
	 * @param values las variables de la plantilla, por ejemplo {@code lockedUntil}
	 * @param sourceEventId el evento que lo originó: el mismo evento no genera dos veces el mismo aviso
	 */
	public record Notice(String typeCode, UUID recipientId, Map<String, String> values, String linkPath,
			String sourceModule, String sourceEntityId, UUID sourceEventId) {

		public Notice {
			values = Map.copyOf(values);
		}

	}

	/** Guarda el aviso. Devuelve false si ya existía para ese evento o si el tipo está inactivo. */
	public boolean send(Notice notice) {
		return notifications.create(notice);
	}

}
