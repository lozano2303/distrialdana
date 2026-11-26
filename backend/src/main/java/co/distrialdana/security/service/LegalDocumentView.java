package co.distrialdana.security.service;

import java.time.Instant;

import co.distrialdana.security.persistence.LegalDocument;

/** Una versión de un documento legal (LegalDocument en el contrato). */
public record LegalDocumentView(Long legalDocumentId, String documentType, String version, String title,
		String contentUrl, Instant effectiveFrom) {

	static LegalDocumentView of(LegalDocument document) {
		return new LegalDocumentView(document.getId(), document.getDocumentType().code(), document.getVersion(),
				document.getTitle(), document.getContentUrl(), document.getEffectiveFrom());
	}

}
