package co.distrialdana.platform;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * El worker cuida el Outbox (ADR-002): reenvía los eventos que su listener no terminó (porque falló o porque el
 * proceso se cayó) y borra los completados viejos, que ya no sirven.
 */
@Component
@Profile("worker")
class EventPublicationJobs {

	/** Un evento sin terminar después de esto se reenvía: el listener falló o el proceso se cayó. */
	static final Duration STALE_AFTER = Duration.ofMinutes(5);

	/** Los completados se guardan una semana, por si hay que revisar qué pasó. */
	static final Duration KEEP_COMPLETED = Duration.ofDays(7);

	private static final long RESUBMIT_LOCK = 0x6f7574626f783031L;

	private static final long CLEANUP_LOCK = 0x6f7574626f783032L;

	private static final Logger log = LoggerFactory.getLogger(EventPublicationJobs.class);

	private final IncompleteEventPublications incomplete;

	private final CompletedEventPublications completed;

	private final AdvisoryLock lock;

	EventPublicationJobs(IncompleteEventPublications incomplete, CompletedEventPublications completed,
			AdvisoryLock lock) {
		this.incomplete = incomplete;
		this.completed = completed;
		this.lock = lock;
	}

	@Scheduled(fixedDelayString = "${distrialdana.events.resubmit-every:5m}", initialDelayString = "1m")
	void resubmitStale() {
		lock.runExclusively(RESUBMIT_LOCK, () -> {
			incomplete.resubmitIncompletePublicationsOlderThan(STALE_AFTER);
			return true;
		});
	}

	@Scheduled(cron = "${distrialdana.events.cleanup-cron:0 45 2 * * *}", zone = "America/Bogota")
	void deleteOldCompleted() {
		lock.runExclusively(CLEANUP_LOCK, () -> {
			completed.deletePublicationsOlderThan(KEEP_COMPLETED);
			log.info("Outbox: se borraron los eventos completados de hace más de {} días", KEEP_COMPLETED.toDays());
			return true;
		});
	}

}
