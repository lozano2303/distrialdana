package co.distrialdana.security.service;

import java.util.List;

/** Una página de la auditoría. {@code nextCursor} es null cuando no hay más. */
public record AuditPage(List<AuditEntryView> items, String nextCursor) {

	public AuditPage {
		items = List.copyOf(items);
	}

}
