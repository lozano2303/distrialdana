package co.distrialdana.storage.service;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Corre la limpieza de archivos cada noche en el worker, antes del respaldo de las 3:00 (13-operations/maintenance.md). */
@Component
@Profile("worker")
class FileCleanupJob {

	private final FileCleanup cleanup;

	FileCleanupJob(FileCleanup cleanup) {
		this.cleanup = cleanup;
	}

	@Scheduled(cron = "${distrialdana.storage.cleanup.cron:0 30 2 * * *}", zone = "America/Bogota")
	void run() {
		cleanup.run();
	}

}
