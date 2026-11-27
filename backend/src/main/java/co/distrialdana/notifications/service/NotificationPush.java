package co.distrialdana.notifications.service;

import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;

/**
 * El aviso al instante (07-api/realtime.md, {@code notification_created}): en el proceso de tiempo real busca el aviso
 * nuevo y el número de la campana, y los envía a {@code /user/queue/notifications} de su dueño.
 */
@Component
@Profile("realtime")
class NotificationPush implements RealtimeRoute {

	static final String TYPE = "notification_created";

	private final NotificationService notifications;

	NotificationPush(NotificationService notifications) {
		this.notifications = notifications;
	}

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
		UUID userId = UUID.fromString(ids.get("userId"));
		UUID notificationId = UUID.fromString(ids.get("notificationId"));
		// Si la borró en el instante, no hay nada que mostrar
		notifications.find(userId, notificationId)
			.ifPresent(notification -> messenger.toUser(userId, "/queue/notifications", TYPE,
					Map.of("notification", notification, "unreadCount", notifications.unreadCount(userId))));
	}

}
