package co.distrialdana.notifications.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.security.Accounts;
import co.distrialdana.security.Accounts.Contact;

/**
 * Encola los correos de los avisos que también van por correo (HU-NOT-001 CA2). Cada correo queda armado, con la
 * dirección que tenía la persona en ese momento; el worker lo envía después ({@link EmailDispatcher}).
 */
@Service
class EmailQueue {

	private static final Logger log = LoggerFactory.getLogger(EmailQueue.class);

	private static final int MAX_SUBJECT = 200;

	private final NamedParameterJdbcTemplate jdbc;

	private final Accounts accounts;

	private final Clock clock;

	EmailQueue(NamedParameterJdbcTemplate jdbc, Accounts accounts, Clock clock) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.clock = clock;
	}

	private record EmailTemplate(String subject, String body) {
	}

	/** Encola el correo si el tipo va por correo y tiene plantilla. Devuelve si quedó encolado. */
	@Transactional(propagation = Propagation.MANDATORY)
	boolean enqueue(short typeId, UUID notificationId, UUID recipientId, Map<String, String> values) {
		List<EmailTemplate> found = jdbc.query("""
				select p.subject, p.body
				from notifications.notification_type t
				join notifications.notification_template p
				  on p.notification_type_id = t.notification_type_id and p.channel = 'email'
				where t.notification_type_id = :typeId and t.sends_email and not t.is_sensitive
				""", new MapSqlParameterSource("typeId", typeId),
				(rs, row) -> new EmailTemplate(rs.getString(1), rs.getString(2)));
		if (found.isEmpty()) {
			return false;
		}
		Optional<Contact> contact = accounts.contactOf(recipientId);
		if (contact.isEmpty()) {
			// Sin cuenta activa no hay a quién escribirle; el aviso de la campana sí queda
			log.info("Correo sin encolar: la cuenta no existe o está inactiva (tipo {})", typeId);
			return false;
		}
		Map<String, String> all = new HashMap<>(values);
		all.put("firstName", contact.get().firstName());
		EmailTemplate template = found.getFirst();
		String subject = NotificationService.render(template.subject(), all);
		jdbc.update("""
				insert into notifications.email_delivery (notification_type_id, notification_id, recipient_app_user_id,
				  recipient_email, subject, body, next_attempt_at, created_at, updated_at)
				values (:typeId, :notificationId, :recipient, :email, :subject, :body, :now, :now, :now)
				""", new MapSqlParameterSource().addValue("typeId", typeId)
			.addValue("notificationId", notificationId)
			.addValue("recipient", recipientId)
			.addValue("email", contact.get().email())
			.addValue("subject", subject.length() > MAX_SUBJECT ? subject.substring(0, MAX_SUBJECT) : subject)
			.addValue("body", greeting(NotificationService.render(template.body(), all)) + "\n")
			.addValue("now", Timestamp.from(clock.instant())));
		return true;
	}

	/** Sin nombre, "Hola :" queda "Hola:". */
	static String greeting(String body) {
		return body.startsWith("Hola :") ? "Hola:" + body.substring("Hola :".length()) : body;
	}

}
