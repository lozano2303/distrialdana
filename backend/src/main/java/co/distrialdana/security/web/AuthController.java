package co.distrialdana.security.web;

import java.net.InetAddress;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.security.service.PasswordResetService;
import co.distrialdana.security.service.RegisterCommand;
import co.distrialdana.security.service.RegistrationService;
import co.distrialdana.security.service.RequestOrigin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Registro, activación y reenvío del código (07-api/contracts/01-security.yaml, etiqueta auth). */
@RestController
@RequestMapping("/api/v1/security/auth")
class AuthController {

	private final RegistrationService registration;

	private final PasswordResetService passwordReset;

	AuthController(RegistrationService registration, PasswordResetService passwordReset) {
		this.registration = registration;
		this.passwordReset = passwordReset;
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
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
		passwordReset.requestReset(request.email(), origin(http));
	}

	/** Cambia la contraseña con el código y cierra todas las sesiones. */
	@PostMapping("/password-reset/confirm")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
		passwordReset.confirmReset(request.email(), request.code(), request.newPassword());
	}

	private static RequestOrigin origin(HttpServletRequest http) {
		return new RequestOrigin(InetAddress.ofLiteral(http.getRemoteAddr()), http.getHeader("User-Agent"));
	}

}
