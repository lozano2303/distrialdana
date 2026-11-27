package co.distrialdana.realtime.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;

/** Si la base no responde, el listener vuelve a intentar con espera y se detiene limpio. */
class RealtimeListenerTests {

	@Test
	void retriesWhileTheDatabaseIsDownAndStopsCleanly() throws SQLException {
		AtomicInteger attempts = new AtomicInteger();
		DataSource down = mock(DataSource.class);
		when(down.getConnection()).thenAnswer(invocation -> {
			attempts.incrementAndGet();
			throw new SQLException("la base no responde");
		});
		RealtimeListener listener = new RealtimeListener(down, mock(RealtimeDispatcher.class));

		listener.start();
		assertThat(listener.isRunning()).isTrue();
		// El primero falla al instante; el segundo, después de esperar un segundo
		await().atMost(Duration.ofSeconds(5)).until(() -> attempts.get() >= 2);
		assertThat(listener.isListening()).isFalse();

		listener.stop();
		assertThat(listener.isRunning()).isFalse();
	}

	@Test
	void eachRetryWaitsTwiceAsLongUpToThirtySeconds() {
		assertThat(RealtimeListener.nextBackoff(Duration.ofSeconds(1))).isEqualTo(Duration.ofSeconds(2));
		assertThat(RealtimeListener.nextBackoff(Duration.ofSeconds(16))).isEqualTo(Duration.ofSeconds(30));
		assertThat(RealtimeListener.nextBackoff(Duration.ofSeconds(30))).isEqualTo(Duration.ofSeconds(30));
	}

}
