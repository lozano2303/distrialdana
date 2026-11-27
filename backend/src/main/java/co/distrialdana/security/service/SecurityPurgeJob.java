package co.distrialdana.security.service;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Corre la purga de Security cada noche en el worker, antes de la limpieza de archivos y del respaldo. */
@Component
@Profile("worker")
class SecurityPurgeJob {

	private final SecurityPurge purge;

	SecurityPurgeJob(SecurityPurge purge) {
		this.purge = purge;
	}

	@Scheduled(cron = "${distrialdana.security.purge.cron:0 15 2 * * *}", zone = "America/Bogota")
	void run() {
		purge.run();
	}

}
