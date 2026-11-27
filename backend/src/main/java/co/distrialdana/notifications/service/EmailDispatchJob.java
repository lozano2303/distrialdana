package co.distrialdana.notifications.service;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** La cola de correos en el worker: una pasada cada 30 segundos, al terminar la anterior. */
@Component
@Profile("worker")
class EmailDispatchJob {

	private final EmailDispatcher dispatcher;

	EmailDispatchJob(EmailDispatcher dispatcher) {
		this.dispatcher = dispatcher;
	}

	@Scheduled(fixedDelayString = "${distrialdana.notifications.email.dispatch-every:30s}", initialDelayString = "10s")
	void run() {
		dispatcher.run();
	}

}
