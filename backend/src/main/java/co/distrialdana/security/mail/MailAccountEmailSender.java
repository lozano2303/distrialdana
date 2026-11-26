package co.distrialdana.security.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import co.distrialdana.security.service.AccountEmailSender;

/**
 * Envía los correos de la cuenta con Spring Mail: en local llegan a Mailpit. Es provisional: cuando exista el
 * módulo de notificaciones, los correos con código pasan por su cola, sin guardar su contenido.
 */
@Component
class MailAccountEmailSender implements AccountEmailSender {

	private final JavaMailSender mailSender;

	private final String from;

	MailAccountEmailSender(JavaMailSender mailSender, @Value("${distrialdana.mail.from}") String from) {
		this.mailSender = mailSender;
		this.from = from;
	}

	@Override
	public void sendActivationCode(String email, String firstName, String code) {
		send(email, "Tu código para activar la cuenta", """
				Hola {nombre}:

				Tu código para activar la cuenta en Distrialdana es:

				{codigo}

				Vence en 15 minutos y sirve una sola vez. Si no te registraste, ignora este correo.
				""".replace("{nombre}", firstName).replace("{codigo}", code));
	}

	@Override
	public void sendPasswordResetCode(String email, String firstName, String code) {
		send(email, "Tu código para cambiar la contraseña", """
				Hola {nombre}:

				Tu código para cambiar la contraseña en Distrialdana es:

				{codigo}

				Vence en 15 minutos y sirve una sola vez. Al cambiarla se cierran todas tus sesiones.
				Si no lo pediste, ignora este correo: tu contraseña sigue igual.
				""".replace("{nombre}", firstName).replace("{codigo}", code));
	}

	@Override
	public void sendAlreadyRegistered(String email) {
		send(email, "Ya tienes una cuenta en Distrialdana", """
				Hola:

				Alguien intentó registrarse con este correo, pero ya tiene una cuenta.
				Si fuiste tú, inicia sesión o recupera tu contraseña. Si no, ignora este correo.
				""");
	}

	private void send(String to, String subject, String text) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(to);
		message.setSubject(subject);
		message.setText(text);
		mailSender.send(message);
	}

}
