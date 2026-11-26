package co.distrialdana.security.service;

/**
 * Lo que sale de un token de identidad de Google ya validado. {@code subject} es el identificador fijo de la
 * persona en Google; el correo puede cambiar.
 */
public record GoogleIdentity(String subject, String email, String givenName, String familyName) {
}
