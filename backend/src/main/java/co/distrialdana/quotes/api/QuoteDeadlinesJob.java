package co.distrialdana.quotes.api;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.QuoteDeadlines;

/** En el worker: cada minuto pone, recuerda y vence los plazos de las cotizaciones (12-ux-ui/quote-deadlines.md). */
@Component
@Profile("worker")
class QuoteDeadlinesJob {

	private final QuoteDeadlines deadlines;

	QuoteDeadlinesJob(QuoteDeadlines deadlines) {
		this.deadlines = deadlines;
	}

	@Scheduled(fixedDelayString = "${distrialdana.quotes.deadlines.every:1m}", initialDelayString = "20s")
	void run() {
		deadlines.run();
	}

}
