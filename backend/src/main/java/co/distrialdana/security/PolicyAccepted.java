package co.distrialdana.security;

import java.util.List;
import java.util.UUID;

/** Un usuario aceptó documentos legales (Ley 1581 de 2012). */
public record PolicyAccepted(UUID userId, List<Long> legalDocumentIds) {

	public PolicyAccepted {
		legalDocumentIds = List.copyOf(legalDocumentIds);
	}

}
