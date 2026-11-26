package co.distrialdana.security.web;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /me/policy-acceptances: las versiones vigentes que la persona acepta. */
record PolicyAcceptanceRequest(
		@NotEmpty(message = "Elige al menos un documento.") @Size(max = 10) List<@NotNull Long> legalDocumentIds) {

	PolicyAcceptanceRequest {
		legalDocumentIds = legalDocumentIds == null ? null : List.copyOf(legalDocumentIds);
	}

}
