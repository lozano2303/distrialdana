package co.distrialdana.notifications.service;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** La purga de avisos cada noche en el worker, después de la de Security y antes de la limpieza de archivos. */
@Component
@Profile("worker")
class NotificationPurgeJob {

	private final NotificationPurge purge;

	NotificationPurgeJob(NotificationPurge purge) {
		this.purge = purge;
	}

	@Scheduled(cron = "${distrialdana.notifications.purge.cron:0 20 2 * * *}", zone = "America/Bogota")
	void run() {
		purge.run();
	}

}
