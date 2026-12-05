package co.distrialdana.notifications.service;

import java.util.Map;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.customers.BusinessRegistrationApproved;
import co.distrialdana.customers.BusinessRegistrationRejected;
import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;

/**
 * Convierte los eventos de Clientes en avisos para el cliente (HU-CUS-002 CA9 y CA10). Los avisos para los revisores de
 * cada agencia esperan a que exista la relación entre el personal y su agencia (Q-054).
 */
@Component
class CustomersNotices {

	private static final String MODULE = "customers";

	private static final String BUSINESS_LINK = "/mi-negocio";

	private final Notifications notifications;

	CustomersNotices(Notifications notifications) {
		this.notifications = notifications;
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
				Map.of("summary", summary, "note", event.note().replaceAll("[.\\s]+$", "")), BUSINESS_LINK, MODULE,
				event.registrationId().toString(), event.eventId()));
	}

}
