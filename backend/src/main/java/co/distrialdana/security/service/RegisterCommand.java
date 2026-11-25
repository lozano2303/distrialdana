package co.distrialdana.security.service;

import java.util.Set;

/** Lo que llega para registrarse. La forma de cada campo ya la revisó la capa web. */
public record RegisterCommand(String email, String password, String firstName, String lastName,
		Set<Long> acceptedDocumentIds) {

	public RegisterCommand {
		acceptedDocumentIds = Set.copyOf(acceptedDocumentIds);
	}

	@Override
	public String toString() {
		// Nunca la contraseña ni los datos personales en los registros
		return "RegisterCommand[acceptedDocumentIds=" + acceptedDocumentIds + "]";
	}

}
