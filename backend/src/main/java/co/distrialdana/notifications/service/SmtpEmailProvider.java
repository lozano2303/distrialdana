package co.distrialdana.notifications.service;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/** Los correos de la cola por SMTP, con Spring Mail. En local llegan a Mailpit. */
@Component
class SmtpEmailProvider implements EmailProvider {

	private final JavaMailSender mailSender;

	private final String from;

	SmtpEmailProvider(JavaMailSender mailSender, @Value("${distrialdana.mail.from}") String from) {
		this.mailSender = mailSender;
		this.from = from;
	}

	@Override
	public String send(OutgoingEmail email) {
		MimeMessage message = mailSender.createMimeMessage();
		try {
			MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
			helper.setFrom(from);
			helper.setTo(email.to());
			helper.setSubject(email.subject());
			helper.setText(email.body());
		}
		catch (MessagingException ex) {
			throw new MailPreparationException("No se pudo armar el correo", ex);
		}
		mailSender.send(message);
		try {
			return message.getMessageID();
		}
		catch (MessagingException ex) {
			return null;
		}
	}

}
