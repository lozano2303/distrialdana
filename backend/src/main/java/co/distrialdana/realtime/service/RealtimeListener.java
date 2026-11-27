package co.distrialdana.realtime.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

import javax.sql.DataSource;

import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.realtime.RealtimeSignals;

/**
 * Escucha el canal {@code realtime} de PostgreSQL (ADR-016) en una conexión propia, en un hilo virtual, y reparte cada
 * aviso. Si la conexión se cae, vuelve a escuchar con una espera creciente, hasta 30 segundos. Lo que llegue mientras
 * tanto se pierde, pero ya está guardado: la web lo pide por REST al reconectarse.
 */
@Component
@Profile("realtime")
class RealtimeListener implements SmartLifecycle {

	private static final Logger log = LoggerFactory.getLogger(RealtimeListener.class);

	private static final int POLL_MILLIS = 1000;

	private static final Duration MAX_BACKOFF = Duration.ofSeconds(30);

	private final DataSource dataSource;

	private final RealtimeDispatcher dispatcher;

	private volatile boolean running;

	private volatile boolean listening;

	private Thread thread;

	RealtimeListener(DataSource dataSource, RealtimeDispatcher dispatcher) {
		this.dataSource = dataSource;
		this.dispatcher = dispatcher;
	}

	@Override
	public synchronized void start() {
		running = true;
		thread = Thread.ofVirtual().name("realtime-listener").start(this::loop);
	}

	@Override
	public synchronized void stop() {
		running = false;
		if (thread != null) {
			thread.interrupt();
		}
	}

	@Override
	public boolean isRunning() {
		return running;
	}

	/** Si ya está escuchando el canal. Sirve a las pruebas para no avisar antes de tiempo. */
	boolean isListening() {
		return listening;
	}

	/** El doble de la espera anterior, hasta 30 segundos. */
	static Duration nextBackoff(Duration current) {
		Duration doubled = current.multipliedBy(2);
		return doubled.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : doubled;
	}

	private void loop() {
		Duration backoff = Duration.ofSeconds(1);
		while (running) {
			try (Connection connection = dataSource.getConnection()) {
				try (Statement statement = connection.createStatement()) {
					statement.execute("LISTEN " + RealtimeSignals.CHANNEL);
				}
				PGConnection pg = connection.unwrap(PGConnection.class);
				listening = true;
				backoff = Duration.ofSeconds(1);
				log.info("Escuchando el canal {}", RealtimeSignals.CHANNEL);
				while (running) {
					PGNotification[] notifications = pg.getNotifications(POLL_MILLIS);
					if (notifications != null) {
						for (PGNotification notification : notifications) {
							dispatcher.dispatch(notification.getParameter());
						}
					}
				}
			}
			catch (SQLException ex) {
				listening = false;
				if (!running) {
					return;
				}
				log.warn("Se perdió la escucha del canal {}; nuevo intento en {} s: {}", RealtimeSignals.CHANNEL,
						backoff.toSeconds(), ex.getMessage());
				try {
					Thread.sleep(backoff);
				}
				catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					return;
				}
				backoff = nextBackoff(backoff);
			}
		}
		listening = false;
	}

}
