package co.distrialdana.security.web;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * El token de identidad que Google le dio a la web o a la app. {@code acceptedDocumentIds} solo se envía la primera
 * vez, cuando el correo no tiene cuenta y la API respondió policy_acceptance_required.
 */
record GoogleLoginRequest(@NotBlank @Size(max = 4096) String idToken, @Size(max = 10) Set<Long> acceptedDocumentIds) {
}
