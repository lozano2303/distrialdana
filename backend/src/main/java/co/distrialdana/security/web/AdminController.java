package co.distrialdana.security.web;

import java.net.InetAddress;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.security.service.RoleAssignmentService;
import co.distrialdana.security.service.RoleView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Rutas del administrador sobre usuarios y roles (contracts/01-security.yaml, etiqueta admin). */
@RestController
@RequestMapping("/api/v1/security")
@PreAuthorize("hasRole('admin')")
class AdminController {

	private final RoleAssignmentService roles;

	AdminController(RoleAssignmentService roles) {
		this.roles = roles;
	}

	@GetMapping("/roles")
	RolesResponse roles() {
		return new RolesResponse(roles.catalog());
	}

	record RolesResponse(List<RoleView> items) {
	}

	@PutMapping("/users/{userId}/roles")
	ResponseEntity<Void> replaceRoles(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ReplaceRolesRequest request, HttpServletRequest http) {
		String tag = roles.replaceRoles(TokenClaims.userId(jwt), userId, request.roles(), ifMatch,
				InetAddress.ofLiteral(http.getRemoteAddr()));
		return ResponseEntity.noContent().eTag(tag).build();
	}

}
