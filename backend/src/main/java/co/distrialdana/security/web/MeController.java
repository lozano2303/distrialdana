package co.distrialdana.security.web;

import java.net.InetAddress;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.service.AccountChangeService;
import co.distrialdana.security.service.LegalDocumentService;
import co.distrialdana.security.service.MeService;
import co.distrialdana.security.service.MeView;
import co.distrialdana.security.service.ProfileChanges;
import co.distrialdana.security.service.Reauthentication;
import co.distrialdana.security.service.RequestOrigin;
import co.distrialdana.security.service.SessionService;
import co.distrialdana.security.service.SessionView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Lo de quien inició sesión (07-api/contracts/01-security.yaml, etiqueta me). */
@RestController
@RequestMapping("/api/v1/security/me")
class MeController {

	private final MeService me;

	private final AccountChangeService account;

	private final SessionService sessions;

	private final LegalDocumentService legalDocuments;

	private final Reauthentication reauthentication;

	/** El token de reautenticación (07-api/authentication.md#reautenticación). */
	static final String REAUTH_HEADER = "X-Reauth-Token";

	MeController(MeService me, AccountChangeService account, SessionService sessions,
			LegalDocumentService legalDocuments, Reauthentication reauthentication) {
		this.me = me;
		this.account = account;
		this.sessions = sessions;
		this.legalDocuments = legalDocuments;
		this.reauthentication = reauthentication;
	}

	@GetMapping
	ResponseEntity<MeView> me(@AuthenticationPrincipal Jwt jwt) {
		MeView view = me.me(TokenClaims.userId(jwt));
		return ResponseEntity.ok().eTag(MeService.profileTag(view)).body(view);
	}

	@PatchMapping("/profile")
	ResponseEntity<MeView> updateProfile(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ProfileUpdateRequest request) {
		MeView view = me.updateProfile(TokenClaims.userId(jwt), ifMatch, new ProfileChanges(request.firstName(),
				request.lastName(), request.documentType(), request.documentNumber(), request.phone()));
		return ResponseEntity.ok().eTag(MeService.profileTag(view)).body(view);
	}

	@PostMapping("/policy-acceptances")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void acceptPolicies(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PolicyAcceptanceRequest request,
			HttpServletRequest http) {
		legalDocuments.accept(TokenClaims.userId(jwt), request.legalDocumentIds(), origin(http));
	}

	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePasswordRequest request,
			HttpServletRequest http) {
		account.changePassword(TokenClaims.userId(jwt), TokenClaims.sessionId(jwt), request.currentPassword(),
				request.newPassword(), origin(http));
	}

	@PostMapping("/email")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void requestEmailChange(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangeEmailRequest request,
			HttpServletRequest http) {
		account.requestEmailChange(TokenClaims.userId(jwt), request.newEmail().strip(), request.password(),
				origin(http));
	}

	@PostMapping("/email/confirm")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void confirmEmailChange(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CodeRequest request) {
		account.confirmEmailChange(TokenClaims.userId(jwt), request.code());
	}

	@GetMapping("/sessions")
	SessionsResponse sessions(@AuthenticationPrincipal Jwt jwt) {
		return new SessionsResponse(sessions.openSessions(TokenClaims.userId(jwt), TokenClaims.sessionId(jwt)));
	}

	@DeleteMapping("/sessions/{sessionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void revokeSession(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId,
			@RequestHeader(name = REAUTH_HEADER, required = false) String reauthToken) {
		reauthentication.require(TokenClaims.userId(jwt), TokenClaims.sessionId(jwt), reauthToken,
				Reauthentication.SESSIONS);
		sessions.revokeMine(TokenClaims.userId(jwt), sessionId);
	}

	@PostMapping("/sessions/revoke-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void revokeOtherSessions(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = REAUTH_HEADER, required = false) String reauthToken) {
		reauthentication.require(TokenClaims.userId(jwt), TokenClaims.sessionId(jwt), reauthToken,
				Reauthentication.SESSIONS);
		sessions.revokeOthers(TokenClaims.userId(jwt), TokenClaims.sessionId(jwt), SessionRevokeReason.LOGOUT);
	}

	private static RequestOrigin origin(HttpServletRequest http) {
		return new RequestOrigin(InetAddress.ofLiteral(http.getRemoteAddr()), http.getHeader("User-Agent"));
	}

	record SessionsResponse(List<SessionView> items) {

		SessionsResponse {
			items = List.copyOf(items);
		}

	}

}
