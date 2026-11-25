package co.distrialdana.security.persistence;

import jakarta.persistence.EnumeratedValue;

/** Tipo de documento legal (Ley 1581 de 2012 y términos). En la base: {@code security.legal_document_type_enum}. */
public enum LegalDocumentType {

	PRIVACY_POLICY("privacy_policy"),
	DATA_PROCESSING_CONSENT("data_processing_consent"),
	TERMS_OF_SERVICE("terms_of_service");

	@EnumeratedValue
	private final String code;

	LegalDocumentType(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

}
