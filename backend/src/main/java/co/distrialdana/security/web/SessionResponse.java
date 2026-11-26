package co.distrialdana.security.web;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Respuesta SessionStarted del contrato. refreshToken solo sale para la app de campo. */
@JsonInclude(JsonInclude.Include.NON_NULL)
record SessionResponse(String accessToken, long expiresIn, String refreshToken) {

	@Override
	public String toString() {
		return "SessionResponse[expiresIn=" + expiresIn + "]";
	}

}
