package co.distrialdana.notifications.service;

import java.util.Map;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.erp.ErpImportFailed;
import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;

/** Convierte los eventos de Integración con el ERP en avisos (HU-ERP-001): a quien subió un reporte que no se cargó. */
@Component
class ErpNotices {

	private static final String MODULE = "erp_integration";

	private static final String IMPORTS_LINK = "/panel/erp/importaciones/";

	private final Notifications notifications;

	ErpNotices(Notifications notifications) {
		this.notifications = notifications;
	}

	@ApplicationModuleListener
	void on(ErpImportFailed event) {
		if (event.uploadedBy() == null) {
			return;
		}
		notifications.send(new Notice("erp_import_failed", event.uploadedBy(),
				Map.of("fileName", event.fileName() == null ? "del ERP" : event.fileName(), "reason", event.reason()),
				IMPORTS_LINK + event.importId(), MODULE, event.importId().toString(), event.eventId()));
	}

}
