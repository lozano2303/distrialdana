package co.distrialdana.quotes.infrastructure;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.customers.CustomerIncidents;
import co.distrialdana.quotes.QuoteCancelled;
import co.distrialdana.quotes.domain.AdvisorCancelReason;

/**
 * Le suma la incidencia al cliente cuando el asesor cancela por posible orden falsa (HU-QUO-014). Escucha quotes, y no
 * customers, porque quotes ya usa customers y al revés sería un ciclo. Va por el Outbox: si falla, se reintenta.
 */
@Component
class FalseOrderIncidents {

	private final CustomerIncidents incidents;

	FalseOrderIncidents(CustomerIncidents incidents) {
		this.incidents = incidents;
	}

	@ApplicationModuleListener
	void on(QuoteCancelled event) {
		if (AdvisorCancelReason.POSSIBLE_FALSE_ORDER.code().equals(event.advisorReason())) {
			incidents.addFalseOrder(event.customerId(), "quotes", event.quoteId(), event.eventId(), event.note(),
					event.advisorId());
		}
	}

}
