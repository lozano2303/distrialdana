package co.distrialdana.security.web;

import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.service.GoogleLoginService;
import co.distrialdana.security.service.RequestOrigin;
import co.distrialdana.security.service.SessionService;
import co.distrialdana.security.service.SessionTokens;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Inicio, renovación y cierre de sesión (07-api/authentication.md).
 * <ul>
 * <li>La web recibe el token de renovación en una cookie HttpOnly, Secure y SameSite=Strict, que solo viaja a las
 * rutas de auth. La app de campo (X-Client-Type: field-app) lo recibe en el cuerpo.</li>
 * <li>Estas rutas exigen X-Requested-With: XMLHttpRequest. Junto con SameSite=Strict, es la protección CSRF de la
 * cookie.</li>
 * </ul>
 */
@RestController
@RequestMapping(SessionController.AUTH_PATH)
class SessionController {

	static final String AUTH_PATH = "/api/v1/security/auth";

	static final String REFRESH_COOKIE = "refresh_token";

	private static final String FIELD_APP = "field-app";

	private static final String XML_HTTP_REQUEST = "XMLHttpRequest";

	private final SessionService sessions;

	private final GoogleLoginService google;

	private final Clock clock;

	SessionController(SessionService sessions, GoogleLoginService google, Clock clock) {
		this.sessions = sessions;
		this.google = google;
		this.clock = clock;
	}

	@PostMapping("/login")
	ResponseEntity<SessionResponse> login(@Valid @RequestBody LoginRequest request,
			@RequestHeader(name = "X-Requested-With", required = false) String requestedWith,
			@RequestHeader(name = "X-Client-Type", required = false) String clientType, HttpServletRequest http) {
		requireRequestedWith(requestedWith);
		SessionTokens tokens = sessions.login(request.email(), request.password(), origin(http));
		return started(tokens, clientType);
	}

	@PostMapping("/google")
	ResponseEntity<SessionResponse> google(@Valid @RequestBody GoogleLoginRequest request,
			@RequestHeader(name = "X-Requested-With", required = false) String requestedWith,
			@RequestHeader(name = "X-Client-Type", required = false) String clientType, HttpServletRequest http) {
		requireRequestedWith(requestedWith);
		SessionTokens tokens = google.login(request.idToken(), request.acceptedDocumentIds(), origin(http));
		return started(tokens, clientType);
	}

	@PostMapping("/refresh")
	ResponseEntity<SessionResponse> refresh(@RequestBody(required = false) RefreshRequest body,
			@CookieValue(name = REFRESH_COOKIE, required = false) String cookie,
			@RequestHeader(name = "X-Requested-With", required = false) String requestedWith,
			@RequestHeader(name = "X-Client-Type", required = false) String clientType) {
		requireRequestedWith(requestedWith);
		String raw = FIELD_APP.equals(clientType) ? (body == null ? null : body.refreshToken()) : cookie;
		if (raw == null || raw.isBlank()) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_refresh_token", "La sesión terminó",
					"Inicia sesión otra vez.");
		}
		return started(sessions.refresh(raw), clientType);
	}

	@PostMapping("/logout")
	ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = "X-Requested-With", required = false) String requestedWith) {
		requireRequestedWith(requestedWith);
		sessions.logout(TokenClaims.sessionId(jwt));
		ResponseCookie cleared = refreshCookie("", Duration.ZERO);
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cleared.toString()).build();
	}

	private ResponseEntity<SessionResponse> started(SessionTokens tokens, String clientType) {
		if (FIELD_APP.equals(clientType)) {
			return ResponseEntity
				.ok(new SessionResponse(tokens.accessToken(), tokens.expiresInSeconds(), tokens.refreshToken()));
		}
		Duration maxAge = Duration.between(clock.instant(), tokens.refreshTokenExpiresAt());
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE, refreshCookie(tokens.refreshToken(), maxAge).toString())
			.body(new SessionResponse(tokens.accessToken(), tokens.expiresInSeconds(), null));
	}

	private static ResponseCookie refreshCookie(String value, Duration maxAge) {
		return ResponseCookie.from(REFRESH_COOKIE, value)
			.httpOnly(true)
			.secure(true)
			.sameSite("Strict")
			.path(AUTH_PATH)
			.maxAge(maxAge)
			.build();
	}

	private static void requireRequestedWith(String requestedWith) {
		if (!XML_HTTP_REQUEST.equals(requestedWith)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "requested_with_required", "Falta un encabezado",
					"Esta ruta exige el encabezado X-Requested-With: XMLHttpRequest.");
		}
	}

	private static RequestOrigin origin(HttpServletRequest http) {
		return new RequestOrigin(InetAddress.ofLiteral(http.getRemoteAddr()), http.getHeader("User-Agent"));
	}

}
