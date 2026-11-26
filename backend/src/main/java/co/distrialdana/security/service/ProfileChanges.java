package co.distrialdana.security.service;

/**
 * Lo que cambia en PATCH /me/profile. {@code null} deja el campo igual; {@code ""} borra el teléfono o el documento.
 */
public record ProfileChanges(String firstName, String lastName, String documentType, String documentNumber,
		String phone) {
}
