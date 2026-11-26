package co.distrialdana.security.service;

import java.util.List;
import java.util.UUID;

/** Mi cuenta: lo que ve quien inició sesión (Me en el contrato). */
public record MeView(UUID userId, String email, boolean emailVerified, String userType, String firstName,
		String lastName, String documentType, String documentNumber, String phone, List<String> roles,
		boolean hasPassword, List<LegalDocumentView> pendingPolicies) {

	public MeView {
		roles = List.copyOf(roles);
		pendingPolicies = List.copyOf(pendingPolicies);
	}

}
