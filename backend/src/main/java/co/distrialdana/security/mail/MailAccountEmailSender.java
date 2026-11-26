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

	@Override
	public void sendPasswordChanged(String email, String firstName) {
		send(email, "Tu contraseña cambió", """
				Hola {nombre}:

				La contraseña de tu cuenta en Distrialdana acaba de cambiar y se cerraron tus otras sesiones.
				Si no fuiste tú, recupera tu contraseña de inmediato con "¿Olvidaste tu contraseña?".
				""".replace("{nombre}", firstName));
	}

	@Override
	public void sendEmailChangeCode(String newEmail, String firstName, String code) {
		send(newEmail, "Tu código para cambiar el correo", """
				Hola {nombre}:

				Tu código para usar este correo en tu cuenta de Distrialdana es:

				{codigo}

				Vence en 15 minutos y sirve una sola vez. Si no lo pediste, ignora este correo.
				""".replace("{nombre}", firstName).replace("{codigo}", code));
	}

	@Override
	public void sendEmailInUse(String email) {
		send(email, "Este correo ya tiene una cuenta en Distrialdana", """
				Hola:

				Alguien quiso cambiar el correo de su cuenta a este, pero este correo ya tiene una cuenta.
				No cambió nada. Si fuiste tú, usa otro correo. Si no, ignora este mensaje.
				""");
	}

	@Override
	public void sendEmailChanged(String oldEmail, String firstName, String maskedNewEmail) {
		send(oldEmail, "El correo de tu cuenta cambió", """
				Hola {nombre}:

				Tu cuenta en Distrialdana ahora usa el correo {nuevo}. A este ya no llegarán mensajes de la cuenta.
				Si no fuiste tú, comunícate con la empresa de inmediato.
				""".replace("{nombre}", firstName).replace("{nuevo}", maskedNewEmail));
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
