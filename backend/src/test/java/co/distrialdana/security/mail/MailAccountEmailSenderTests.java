package co.distrialdana.security.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class MailAccountEmailSenderTests {

	private final JavaMailSender mailSender = mock(JavaMailSender.class);

	private final MailAccountEmailSender sender = new MailAccountEmailSender(mailSender, "no-responder@example.com",
			Runnable::run);

	private SimpleMailMessage sent() {
		ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(message.capture());
		return message.getValue();
	}

	@Test
	void theActivationEmailCarriesTheCode() {
		sender.sendActivationCode("laura@example.com", "Laura", "482913");

		SimpleMailMessage message = sent();
		assertThat(message.getFrom()).isEqualTo("no-responder@example.com");
		assertThat(message.getTo()).containsExactly("laura@example.com");
		assertThat(message.getSubject()).contains("activar");
		assertThat(message.getText()).contains("Hola Laura", "482913", "15 minutos");
	}

	@Test
	void thePasswordResetEmailCarriesTheCode() {
		sender.sendPasswordResetCode("laura@example.com", "Laura", "730154");

		SimpleMailMessage message = sent();
		assertThat(message.getSubject()).contains("contraseña");
		assertThat(message.getText()).contains("Hola Laura", "730154", "se cierran todas tus sesiones");
	}

	@Test
	void theAlreadyRegisteredEmailHasNoCode() {
		sender.sendAlreadyRegistered("laura@example.com");

		SimpleMailMessage message = sent();
		assertThat(message.getTo()).containsExactly("laura@example.com");
		assertThat(message.getText()).contains("ya tiene una cuenta").doesNotContainPattern("\\d{6}");
	}

	/** F-03: el correo sale después del commit; si la transacción se deshace, no sale. */
	@Test
	void insideATransactionTheEmailWaitsForTheCommit() {
		TransactionSynchronizationManager.initSynchronization();
		try {
			sender.sendActivationCode("laura@example.com", "Laura", "482913");
			verifyNoInteractions(mailSender);

			TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
			assertThat(sent().getTo()).containsExactly("laura@example.com");
		}
		finally {
			TransactionSynchronizationManager.clearSynchronization();
		}
	}

	@Test
	void aRolledBackTransactionSendsNothing() {
		TransactionSynchronizationManager.initSynchronization();
		try {
			sender.sendActivationCode("laura@example.com", "Laura", "482913");
			TransactionSynchronizationManager.getSynchronizations()
				.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
		}
		finally {
			TransactionSynchronizationManager.clearSynchronization();
		}
		verifyNoInteractions(mailSender);
	}

	@Test
	void aMailServerFailureDoesNotReachTheCaller() {
		doThrow(new MailSendException("Couldn't connect to host")).when(mailSender).send(any(SimpleMailMessage.class));

		assertThatCode(() -> sender.sendActivationCode("laura@example.com", "Laura", "482913")).doesNotThrowAnyException();
	}

}
