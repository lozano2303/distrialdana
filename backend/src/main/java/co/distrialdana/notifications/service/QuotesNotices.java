package co.distrialdana.notifications.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.locations.AgencyStaff;
import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;
import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.security.Accounts;

/**
 * Los avisos de las cotizaciones (12-ux-ui/quote-request.md). La solicitud nueva les llega a los asesores de la agencia
 * y a los que no tienen agencia (Q-054). Va sin enlace hasta que el asesor la pueda tomar (HU-QUO-003).
 */
@Component
class QuotesNotices {

	private static final Set<String> ADVISORS = Set.of("sales_advisor");

	private final Notifications notifications;

	private final Accounts accounts;

	private final AgencyStaff agencyStaff;

	QuotesNotices(Notifications notifications, Accounts accounts, AgencyStaff agencyStaff) {
		this.notifications = notifications;
		this.accounts = accounts;
		this.agencyStaff = agencyStaff;
	}

	@ApplicationModuleListener
	void on(QuoteRequested event) {
		Set<UUID> advisors = accounts.staffWithAnyRole(ADVISORS);
		Map<UUID, Integer> assigned = agencyStaff.agencyOf(advisors);
		String boxes = event.totalBoxes() == 1 ? "1 caja" : event.totalBoxes() + " cajas";
		advisors.stream()
			.filter(advisor -> assigned.getOrDefault(advisor, event.agencyId()) == event.agencyId())
			.forEach(advisor -> notifications.send(new Notice("quote_requested", advisor,
					Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName(), "boxes", boxes),
					null, "quotes", event.quoteId().toString(), event.eventId())));
	}

}
