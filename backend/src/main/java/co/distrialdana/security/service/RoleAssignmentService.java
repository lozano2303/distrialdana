package co.distrialdana.security.service;

import java.net.InetAddress;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.UserRolesChanged;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.AuditLog;
import co.distrialdana.security.persistence.AuditLogRepository;
import co.distrialdana.security.persistence.Permission;
import co.distrialdana.security.persistence.Role;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;

/**
 * El administrador asigna los roles de un usuario (HU-SEC-005).
 * <ul>
 * <li>Cada rol solo se asigna a su tipo de usuario: un cliente no puede ser administrador.</li>
 * <li>La plataforma nunca se queda sin un administrador activo.</li>
 * <li>Cada cambio queda en audit_log con los roles de antes y los de después.</li>
 * <li>Los roles nuevos llegan al token en la siguiente renovación, máximo 15 minutos (ADR-006).</li>
 * </ul>
 */
@Service
public class RoleAssignmentService {

	static final String ADMIN = "admin";

	private final AppUserRepository users;

	private final RoleRepository roles;

	private final UserRoleRepository userRoles;

	private final AuditLogRepository audit;

	private final ApplicationEventPublisher events;

	RoleAssignmentService(AppUserRepository users, RoleRepository roles, UserRoleRepository userRoles,
			AuditLogRepository audit, ApplicationEventPublisher events) {
		this.users = users;
		this.roles = roles;
		this.userRoles = userRoles;
		this.audit = audit;
		this.events = events;
	}

	@Transactional(readOnly = true)
	public List<RoleView> catalog() {
		return roles.findAllByOrderByIdAsc()
			.stream()
			.map(role -> new RoleView(role.getCode(), role.getName(), role.getDescription(),
					role.getUserType().code(),
					role.getPermissions().stream().map(Permission::getCode).sorted().toList()))
			.toList();
	}

	/**
	 * Reemplaza los roles del usuario y devuelve su versión nueva, para el ETag. {@code ifMatch} es opcional por ahora:
	 * si llega y no es la versión actual de GET /users/{userId}, alguien cambió el usuario antes y responde 412.
	 */
	@Transactional
	public String replaceRoles(UUID adminId, UUID userId, Collection<String> requested, String ifMatch,
			InetAddress ipAddress) {
		AppUser user = users.findById(userId).orElseThrow(RoleAssignmentService::userNotFound);
		List<UserRole> current = userRoles.findByUserId(userId);
		Set<String> before = current.stream()
			.map(assigned -> assigned.getRole().getCode())
			.collect(Collectors.toCollection(TreeSet::new));
		String status = user.getStatus().getCode();
		if (ifMatch != null && !"*".equals(ifMatch) && !UserTags.of(status, before).equals(ifMatch)) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Alguien cambió este usuario",
					"Los roles o el estado de este usuario cambiaron mientras los editabas. Vuelve a cargarlo.");
		}

		Set<String> wanted = new TreeSet<>(requested);
		Map<String, Role> found = roles.findByCodeIn(wanted)
			.stream()
			.collect(Collectors.toMap(Role::getCode, Function.identity()));
		Set<String> unknown = new TreeSet<>(wanted);
		unknown.removeAll(found.keySet());
		if (!unknown.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_role", "Ese rol no existe",
					"No existe el rol " + String.join(", ", unknown) + ".");
		}
		for (Role role : found.values()) {
			if (role.getUserType() != user.getUserType()) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "role_not_allowed",
						"Ese rol no es para este usuario", "El rol " + role.getCode()
								+ " no se puede asignar a un usuario de tipo " + user.getUserType().code() + ".");
			}
		}
		if (before.equals(wanted)) {
			return UserTags.of(status, before);
		}
		if (before.contains(ADMIN) && !wanted.contains(ADMIN)) {
			requireAnotherAdmin(userId);
		}

		AppUser admin = users.getReferenceById(adminId);
		List<String> removedNames = new java.util.ArrayList<>();
		for (UserRole assigned : current) {
			if (!wanted.contains(assigned.getRole().getCode())) {
				removedNames.add(assigned.getRole().getName());
				userRoles.delete(assigned);
			}
		}
		for (String code : wanted) {
			if (!before.contains(code)) {
				userRoles.save(new UserRole(user, found.get(code), admin));
			}
		}
		audit.save(new AuditLog(admin, "security", "user_role.update", "app_user", userId.toString(),
				rolesJson(before), rolesJson(wanted), ipAddress));
		List<String> addedNames = wanted.stream()
			.filter(code -> !before.contains(code))
			.map(code -> found.get(code).getName())
			.toList();
		events.publishEvent(UserRolesChanged.of(userId, addedNames, removedNames));
		return UserTags.of(status, wanted);
	}

	/** Con la fila del rol bloqueada, dos quitas a la vez no pueden dejar la plataforma sin administrador. */
	private void requireAnotherAdmin(UUID userId) {
		roles.lockByCode(ADMIN);
		if (userRoles.countActiveWithRoleExcept(ADMIN, userId) == 0) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "last_admin", "Es el último administrador",
					"Asigna el rol de administrador a otra cuenta activa antes de quitárselo a esta.");
		}
	}

	/** Los códigos salen del catálogo (minúsculas y guion bajo), así que no hace falta escaparlos. */
	private static String rolesJson(Set<String> codes) {
		return codes.stream().map(code -> "\"" + code + "\"").collect(Collectors.joining(",", "{\"roles\":[", "]}"));
	}

	private static ApiException userNotFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe ese usuario",
				"No encontramos el usuario.");
	}

}
