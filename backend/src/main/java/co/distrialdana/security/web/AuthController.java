package co.distrialdana.security.web;

import java.net.InetAddress;
import java.time.Duration;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ClientNetwork;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;
import co.distrialdana.security.service.PasswordResetService;
import co.distrialdana.security.service.RegisterCommand;
import co.distrialdana.security.service.RegistrationService;
import co.distrialdana.security.service.RequestOrigin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Registro, activación, reenvío del código y recuperación (07-api/contracts/01-security.yaml, etiqueta auth). Las
 * rutas que envían correos tienen límites por IP y por correo (TD-012), para que nadie llene el buzón de otro ni use
 * la API para enviar correos en masa.
 */
@RestController
@RequestMapping("/api/v1/security/auth")
class AuthController {

	static final RateLimit REGISTER_PER_IP = new RateLimit("register-ip", 5, Duration.ofHours(1));

	/** Reenviar un código y pedir la recuperación comparten contadores: los dos envían un correo con código. */
	static final RateLimit CODES_PER_EMAIL = new RateLimit("codes-email", 3, Duration.ofMinutes(15));

	static final RateLimit CODES_PER_IP = new RateLimit("codes-ip", 10, Duration.ofMinutes(15));

	private final RegistrationService registration;

	private final PasswordResetService passwordReset;

	private final RateLimiter limiter;

	AuthController(RegistrationService registration, PasswordResetService passwordReset, RateLimiter limiter) {
		this.registration = registration;
		this.passwordReset = passwordReset;
		this.limiter = limiter;
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
		limiter.check(REGISTER_PER_IP, ClientNetwork.of(http.getRemoteAddr()));
		registration.register(new RegisterCommand(request.email(), request.password(), request.firstName().strip(),
				request.lastName().strip(), request.acceptedDocumentIds()), origin(http));
	}

	@PostMapping("/activate")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void activate(@Valid @RequestBody CodeConfirmationRequest request) {
		registration.activate(request.email(), request.code());
	}

	/** Responde 202 siempre, exista o no la cuenta. */
	@PostMapping("/codes/resend")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void resendCode(@Valid @RequestBody ResendCodeRequest request, HttpServletRequest http) {
		checkCodeLimits(request.email(), http);
		if ("account_activation".equals(request.purpose())) {
			registration.resendActivationCode(request.email(), origin(http));
		}
		else {
			passwordReset.requestReset(request.email(), origin(http));
		}
	}

	/** Responde 202 siempre, exista o no la cuenta (HU-SEC-003). */
	@PostMapping("/password-reset")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request, HttpServletRequest http) {
		checkCodeLimits(request.email(), http);
		passwordReset.requestReset(request.email(), origin(http));
	}

	/** Cambia la contraseña con el código y cierra todas las sesiones. */
	@PostMapping("/password-reset/confirm")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
		passwordReset.confirmReset(request.email(), request.code(), request.newPassword());
	}

	/** Primero la IP y después el correo. El límite aplica exista o no la cuenta: no revela nada. */
	private void checkCodeLimits(String email, HttpServletRequest http) {
		limiter.check(CODES_PER_IP, ClientNetwork.of(http.getRemoteAddr()));
		limiter.check(CODES_PER_EMAIL, email);
	}

	private static RequestOrigin origin(HttpServletRequest http) {
		return new RequestOrigin(InetAddress.ofLiteral(http.getRemoteAddr()), http.getHeader("User-Agent"));
	}

}
