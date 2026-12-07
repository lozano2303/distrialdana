package co.distrialdana.erp.api;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import co.distrialdana.erp.application.ImportProcessing;

/** En el worker: revisa cada 15 segundos si hay importaciones en espera y las procesa una por una. */
@Component
@Profile("worker")
class ImportWorkerJob {

	private final ImportProcessing processing;

	ImportWorkerJob(ImportProcessing processing) {
		this.processing = processing;
	}

	@Scheduled(fixedDelayString = "${distrialdana.erp.imports.check-every:15s}", initialDelayString = "20s")
	void run() {
		while (processing.runNext()) {
			// Sigue con la siguiente
		}
	}

}
