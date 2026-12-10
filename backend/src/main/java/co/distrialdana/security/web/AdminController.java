package co.distrialdana.security.web;

import java.net.InetAddress;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.service.AuditPage;
import co.distrialdana.security.service.RoleAssignmentService;
import co.distrialdana.security.service.RoleView;
import co.distrialdana.security.service.UserAdminService;
import co.distrialdana.security.service.UserPage;
import co.distrialdana.security.service.UserSummaryView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Rutas del administrador sobre usuarios, roles y auditoría (contracts/01-security.yaml, etiqueta admin). */
@RestController
@RequestMapping("/api/v1/security")
@PreAuthorize("hasRole('admin')")
class AdminController {

	private static final int MAX_PAGE_SIZE = 100;

	private final RoleAssignmentService roles;

	private final UserAdminService admin;

	AdminController(RoleAssignmentService roles, UserAdminService admin) {
		this.roles = roles;
		this.admin = admin;
	}

	@GetMapping("/roles")
	RolesResponse roles() {
		return new RolesResponse(roles.catalog());
	}

	record RolesResponse(List<RoleView> items) {
	}

	@GetMapping("/users")
	UserPage users(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
			@RequestParam(required = false) String role, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String sort) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw badPaging();
		}
		return admin.search(q, status, role, page, size, sort);
	}

	@GetMapping("/users/{userId}")
	ResponseEntity<UserSummaryView> user(@PathVariable UUID userId) {
		UserSummaryView user = admin.get(userId);
		return ResponseEntity.ok().eTag(UserAdminService.tag(user)).body(user);
	}

	@PostMapping("/users/{userId}/status")
	ResponseEntity<Void> changeStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody StatusChangeRequest request, HttpServletRequest http) {
		String tag = admin.changeStatus(TokenClaims.userId(jwt), userId, request.status(), request.reason(), ifMatch,
				ip(http));
		return ResponseEntity.noContent().eTag(tag).build();
	}

	@PostMapping("/users/{userId}/unlock")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unlock(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId, HttpServletRequest http) {
		admin.unlock(TokenClaims.userId(jwt), userId, ip(http));
	}

	@PutMapping("/users/{userId}/roles")
	ResponseEntity<Void> replaceRoles(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ReplaceRolesRequest request, HttpServletRequest http) {
		String tag = roles.replaceRoles(TokenClaims.userId(jwt), userId, request.roles(), ifMatch, ip(http));
		return ResponseEntity.noContent().eTag(tag).build();
	}

	@GetMapping("/audit-log")
	AuditPage auditLog(@RequestParam(required = false) String module,
			@RequestParam(required = false) String entityName, @RequestParam(required = false) String entityId,
			@RequestParam(required = false) UUID userId,
			@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "20") int limit,
			@RequestParam(required = false) String after) {
		if (limit < 1 || limit > MAX_PAGE_SIZE) {
			throw badPaging();
		}
		if (from != null && to != null && from.isAfter(to)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_date_range", "Las fechas no cuadran",
					"La fecha \"desde\" debe ser anterior o igual a la fecha \"hasta\".");
		}
		return admin.auditLog(module, entityName, entityId, userId, from, to, limit, after);
	}

	private static InetAddress ip(HttpServletRequest http) {
		return InetAddress.ofLiteral(http.getRemoteAddr());
	}

	private static ApiException badPaging() {
		return new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
				"page empieza en 0, y size o limit van de 1 a 100.");
	}

}
