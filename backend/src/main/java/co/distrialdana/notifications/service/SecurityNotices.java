package co.distrialdana.notifications.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;
import co.distrialdana.security.AccountLocked;
import co.distrialdana.security.PasswordChanged;
import co.distrialdana.security.SessionClosedAfterFailedReauth;
import co.distrialdana.security.UserRolesChanged;

/**
 * Convierte los eventos de Security en avisos. Llegan por el Outbox (ADR-002): después de confirmar el cambio, aparte
 * de la petición, y si algo falla el worker los reenvía.
 */
@Component
class SecurityNotices {

	/** Fechas como las lee una persona en Colombia: "27 de noviembre, 3:45 p. m.". */
	static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d 'de' MMMM, h:mm a", Locale.forLanguageTag("es-CO"))
		.withZone(ZoneId.of("America/Bogota"));

	private static final String MODULE = "security";

	private static final String ACCOUNT_LINK = "/cuenta/seguridad";

	private final Notifications notifications;

	SecurityNotices(Notifications notifications) {
		this.notifications = notifications;
	}

	@ApplicationModuleListener
	void on(AccountLocked event) {
		notifications.send(new Notice("account_locked", event.userId(),
				Map.of("lockedUntil", WHEN.format(event.lockedUntil())), ACCOUNT_LINK, MODULE,
				event.userId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(SessionClosedAfterFailedReauth event) {
		notifications.send(new Notice("session_closed_reauth_failed", event.userId(),
				Map.of("device", event.device(), "lockedUntil", WHEN.format(event.lockedUntil())), ACCOUNT_LINK, MODULE,
				event.userId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(PasswordChanged event) {
		notifications.send(new Notice("password_changed", event.userId(),
				Map.of("changedAt", WHEN.format(event.changedAt())), ACCOUNT_LINK, MODULE, event.userId().toString(),
				event.eventId()));
	}

	@ApplicationModuleListener
	void on(UserRolesChanged event) {
		notifications.send(new Notice("roles_changed", event.userId(),
				Map.of("changes", describe(event.added(), event.removed())), null, MODULE, event.userId().toString(),
				event.eventId()));
	}

	/** "Ahora tienes el rol Asesor comercial. Ya no tienes el rol Facturación." */
	static String describe(List<String> added, List<String> removed) {
		StringBuilder text = new StringBuilder();
		if (!added.isEmpty()) {
			text.append(added.size() == 1 ? "Ahora tienes el rol " : "Ahora tienes los roles ")
				.append(join(added))
				.append(". ");
		}
		if (!removed.isEmpty()) {
			text.append(removed.size() == 1 ? "Ya no tienes el rol " : "Ya no tienes los roles ")
				.append(join(removed))
				.append(". ");
		}
		return text.toString().strip();
	}

	private static String join(List<String> names) {
		if (names.size() == 1) {
			return names.getFirst();
		}
		return String.join(", ", names.subList(0, names.size() - 1)) + " y " + names.getLast();
	}

}
