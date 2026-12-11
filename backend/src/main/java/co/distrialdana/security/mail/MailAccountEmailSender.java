package co.distrialdana.security.mail;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import co.distrialdana.security.service.AccountEmailSender;

/**
 * Envía los correos de la cuenta con Spring Mail: en local llegan a Mailpit. No pasan por la cola de
 * notificaciones: así los códigos nunca quedan guardados. Los avisos (por ejemplo, "tu contraseña cambió") sí salen de
 * esa cola.
 * <p>
 * Salen después del commit y en otro hilo (hallazgo F-03 de las pruebas de ruptura): antes salían dentro de la
 * transacción, y si el servidor de correo fallaba la petición respondía 500 y se deshacía, o se quedaba esperando con
 * la conexión de la base tomada. Si el correo falla, queda en el log y la persona pide otro código.
 */
@Component
class MailAccountEmailSender implements AccountEmailSender {

	private static final Logger log = LoggerFactory.getLogger(MailAccountEmailSender.class);

	private final JavaMailSender mailSender;

	private final String from;

	private final Executor executor;

	@Autowired
	MailAccountEmailSender(JavaMailSender mailSender, @Value("${distrialdana.mail.from}") String from) {
		// Hilos virtuales: cada correo espera la red a lo sumo los timeouts de spring.mail (5 s)
		this(mailSender, from, Executors.newVirtualThreadPerTaskExecutor());
	}

	MailAccountEmailSender(JavaMailSender mailSender, String from, Executor executor) {
		this.mailSender = mailSender;
		this.from = from;
		this.executor = executor;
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
		Runnable deliver = () -> deliver(message);
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			// Si la transacción se deshace, el correo no sale
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					executor.execute(deliver);
				}
			});
		}
		else {
			executor.execute(deliver);
		}
	}

	private void deliver(SimpleMailMessage message) {
		try {
			mailSender.send(message);
		}
		catch (MailException ex) {
			// Sin el destinatario ni el texto en el log: el texto puede traer un código
			log.warn("No salió el correo \"{}\": {}", message.getSubject(), ex.getMessage());
		}
	}

}
