package co.distrialdana.notifications.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.customers.BusinessBranchDisabled;
import co.distrialdana.customers.BusinessBranchEnabled;
import co.distrialdana.customers.BusinessChangeApproved;
import co.distrialdana.customers.BusinessChangeRejected;
import co.distrialdana.customers.BusinessChangeSentToCredit;
import co.distrialdana.customers.BusinessChangeSubmitted;
import co.distrialdana.customers.BusinessRegistrationApproved;
import co.distrialdana.customers.BusinessRegistrationRejected;
import co.distrialdana.customers.BusinessRegistrationSubmitted;
import co.distrialdana.customers.CustomerReservationsRestored;
import co.distrialdana.customers.CustomerReservationsSuspended;
import co.distrialdana.customers.NewCustomerSentToCredit;
import co.distrialdana.customers.QuickReviewRequested;
import co.distrialdana.locations.AgencyStaff;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;
import co.distrialdana.security.Accounts;

/**
 * Convierte los eventos de Clientes en avisos (HU-CUS-002). Al cliente, cuando aprueban o rechazan su registro (CA9 y
 * CA10), cuando deshabilitan o habilitan una de sus sucursales (HU-CUS-007) y cuando aprueban o rechazan un cambio que
 * pidió (HU-CUS-005). Al personal (Q-054): el registro nuevo, la verificación rápida y el cambio de un negocio, a los
 * asesores y administradores de la agencia de cada sucursal y a los que no tienen agencia; el cliente o la sucursal que
 * no está en el ERP, a todos los de cartera. Cuando se suspenden las reservas de un negocio, a los administradores de sus
 * agencias, y al cliente cuando se las levantan (HU-CUS-003).
 */
@Component
class CustomersNotices {

	private static final String MODULE = "customers";

	private static final String BUSINESS_LINK = "/mi-negocio";

	private static final String REVIEW_LINK = "/panel/clientes/registros/";

	private static final String CHANGE_LINK = REVIEW_LINK + "cambios/";

	private static final String CUSTOMER_LINK = "/panel/clientes/";

	private static final Set<String> REVIEWERS = Set.of("sales_advisor", "admin");

	private static final Set<String> ADMINS = Set.of("admin");

	private static final Set<String> CREDIT = Set.of("billing");

	private final Notifications notifications;

	private final Accounts accounts;

	private final AgencyStaff agencyStaff;

	private final Municipalities municipalities;

	CustomersNotices(Notifications notifications, Accounts accounts, AgencyStaff agencyStaff,
			Municipalities municipalities) {
		this.notifications = notifications;
		this.accounts = accounts;
		this.agencyStaff = agencyStaff;
		this.municipalities = municipalities;
	}

	@ApplicationModuleListener
	void on(BusinessRegistrationApproved event) {
		notifications.send(new Notice("business_registration_approved", event.userId(),
				Map.of("businessName", event.businessName()), BUSINESS_LINK, MODULE, event.registrationId().toString(),
				event.eventId()));
	}

	@ApplicationModuleListener
	void on(BusinessRegistrationRejected event) {
		String summary = event.revoked() ? "Retiramos la aprobación de " + event.businessName() + "."
				: "No pudimos aprobar " + event.businessName() + ".";
		notifications.send(new Notice("business_registration_rejected", event.userId(),
				Map.of("summary", summary, "note", withoutFinalPeriod(event.note())), BUSINESS_LINK, MODULE,
				event.registrationId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(BusinessBranchDisabled event) {
		notifications.send(new Notice("business_branch_disabled", event.userId(),
				Map.of("address", event.address(), "reason", withoutFinalPeriod(event.reason())), BUSINESS_LINK, MODULE,
				event.registrationId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(BusinessBranchEnabled event) {
		notifications.send(new Notice("business_branch_enabled", event.userId(), Map.of("address", event.address()),
				BUSINESS_LINK, MODULE, event.registrationId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(BusinessRegistrationSubmitted event) {
		toStaff("business_registration_submitted", reviewers(event.municipalityIds()), event.businessName(),
				event.registrationId(), event.eventId());
	}

	@ApplicationModuleListener
	void on(QuickReviewRequested event) {
		toStaff("quick_review_requested", reviewers(event.municipalityIds()), event.businessName(),
				event.registrationId(), event.eventId());
	}

	@ApplicationModuleListener
	void on(NewCustomerSentToCredit event) {
		toStaff("new_customer_sent_to_credit", accounts.staffWithAnyRole(CREDIT), event.businessName(),
				event.registrationId(), event.eventId());
	}

	@ApplicationModuleListener
	void on(BusinessChangeSubmitted event) {
		toStaff("business_change_submitted", reviewers(event.municipalityIds()), event.businessName(), CHANGE_LINK,
				event.changeId(), event.eventId());
	}

	@ApplicationModuleListener
	void on(BusinessChangeSentToCredit event) {
		toStaff("business_change_sent_to_credit", accounts.staffWithAnyRole(CREDIT), event.businessName(), CHANGE_LINK,
				event.changeId(), event.eventId());
	}

	@ApplicationModuleListener
	void on(BusinessChangeApproved event) {
		String summary = switch (event.changeType()) {
			case "main_info" -> "Ya quedaron la razón social y el nombre que pediste.";
			case "new_branch" -> "Agregamos tu sucursal " + event.address() + ".";
			default -> "Actualizamos los datos de tu sucursal " + event.address() + ".";
		};
		notifications.send(new Notice("business_change_approved", event.userId(), Map.of("summary", summary),
				BUSINESS_LINK, MODULE, event.changeId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(BusinessChangeRejected event) {
		String summary = switch (event.changeType()) {
			case "main_info" -> "No cambiamos la razón social ni el nombre de tu negocio.";
			case "new_branch" -> "No agregamos la sucursal " + event.address() + ".";
			default -> "No cambiamos los datos de tu sucursal a " + event.address() + ".";
		};
		notifications.send(new Notice("business_change_rejected", event.userId(),
				Map.of("summary", summary, "note", withoutFinalPeriod(event.note())), BUSINESS_LINK, MODULE,
				event.changeId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(CustomerReservationsSuspended event) {
		for (UUID recipient : staffOf(event.agencyIds(), ADMINS)) {
			notifications.send(new Notice("customer_reservations_suspended", recipient,
					Map.of("businessName", event.businessName(), "count", String.valueOf(event.count()), "days",
							String.valueOf(event.days())),
					CUSTOMER_LINK + event.customerId(), MODULE, event.customerId().toString(), event.eventId()));
		}
	}

	/** Sin cuenta no hay a quién avisarle. */
	@ApplicationModuleListener
	void on(CustomerReservationsRestored event) {
		if (event.userId() != null) {
			notifications.send(new Notice("customer_reservations_restored", event.userId(), Map.of(), "/catalogo", MODULE,
					event.customerId().toString(), event.eventId()));
		}
	}

	/** Los asesores y administradores de las agencias de esos municipios, y los que no tienen agencia. */
	private Set<UUID> reviewers(Set<Integer> municipalityIds) {
		return staffOf(Set.copyOf(municipalities.agencies(municipalityIds).values()), REVIEWERS);
	}

	/** Los de esos roles que trabajan en alguna de esas agencias, y los que no tienen agencia. */
	private Set<UUID> staffOf(Set<Integer> agencies, Set<String> roles) {
		Set<UUID> candidates = accounts.staffWithAnyRole(roles);
		Map<UUID, Integer> assigned = agencyStaff.agencyOf(candidates);
		return candidates.stream()
			.filter(userId -> !assigned.containsKey(userId) || agencies.contains(assigned.get(userId)))
			.collect(Collectors.toSet());
	}

	/** La plantilla ya pone el punto después del motivo. */
	private static String withoutFinalPeriod(String reason) {
		return reason.replaceAll("[.\\s]+$", "");
	}

	private void toStaff(String type, Set<UUID> recipients, String businessName, UUID registrationId, UUID eventId) {
		toStaff(type, recipients, businessName, REVIEW_LINK, registrationId, eventId);
	}

	private void toStaff(String type, Set<UUID> recipients, String businessName, String link, UUID entityId,
			UUID eventId) {
		for (UUID recipient : recipients) {
			notifications.send(new Notice(type, recipient, Map.of("businessName", businessName),
					link + entityId, MODULE, entityId.toString(), eventId));
		}
	}

}
