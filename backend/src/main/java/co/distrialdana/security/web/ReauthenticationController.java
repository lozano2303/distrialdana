package co.distrialdana.security.web;

import java.net.InetAddress;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.security.service.Reauthentication;
import co.distrialdana.security.service.RequestOrigin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** POST /auth/reauthenticate (contracts/01-security.yaml). Exige sesión: no está en las rutas públicas. */
@RestController
@RequestMapping("/api/v1/security/auth")
class ReauthenticationController {

	private final Reauthentication reauthentication;

	ReauthenticationController(Reauthentication reauthentication) {
		this.reauthentication = reauthentication;
	}

	record ReauthResponse(String reauthToken, long expiresIn) {
	}

	@PostMapping("/reauthenticate")
	ReauthResponse reauthenticate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReauthenticateRequest request,
			HttpServletRequest http) {
		String token = reauthentication.reauthenticate(TokenClaims.userId(jwt), TokenClaims.sessionId(jwt),
				request.password(), request.purpose(),
				new RequestOrigin(InetAddress.ofLiteral(http.getRemoteAddr()), http.getHeader("User-Agent")));
		return new ReauthResponse(token, Reauthentication.validitySeconds());
	}

}
