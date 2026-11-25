package co.distrialdana.security.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.security.service.MeService;
import co.distrialdana.security.service.MeView;

/** Lo de quien inició sesión (07-api/contracts/01-security.yaml, etiqueta me). */
@RestController
@RequestMapping("/api/v1/security/me")
class MeController {

	private final MeService me;

	MeController(MeService me) {
		this.me = me;
	}

	@GetMapping
	MeView me(@AuthenticationPrincipal Jwt jwt) {
		return me.me(TokenClaims.userId(jwt));
	}

}
