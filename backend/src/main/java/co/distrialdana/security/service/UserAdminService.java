package co.distrialdana.security.service;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AccountLockout;
import co.distrialdana.security.persistence.AccountLockoutRepository;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.AuditLog;
import co.distrialdana.security.persistence.AuditLogRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatus;
import co.distrialdana.security.persistence.UserStatusHistory;
import co.distrialdana.security.persistence.UserStatusHistoryRepository;
import co.distrialdana.security.persistence.UserStatusRepository;

/**
 * Lo que hace el administrador con los usuarios: buscarlos, verlos, cambiar su estado, desbloquearlos y consultar la
 * auditoría (contracts/01-security.yaml, etiqueta admin).
 * <ul>
 * <li>Cambiar el estado exige If-Match con la versión del usuario (estado y roles).</li>
 * <li>Nadie cambia su propio estado, y la plataforma nunca se queda sin un administrador activo.</li>
 * <li>Suspender o desactivar cierra todas las sesiones de la cuenta.</li>
 * <li>Los cambios quedan en user_status_history y en audit_log.</li>
 * </ul>
 * Las consultas usan SQL fijo con parámetros: los filtros vacíos se resuelven en la base, no armando el texto.
 */
@Service
public class UserAdminService {

	private static final String ADMIN = "admin";

	private static final String ACTIVE = "active";

	private static final String PENDING_ACTIVATION = "pending_activation";

	private static final String INACTIVE = "inactive";

	private static final Set<String> SORTS = Set.of("createdAt,asc", "createdAt,desc", "email,asc", "email,desc",
			"lastLoginAt,asc", "lastLoginAt,desc");

	private static final String USER_COLUMNS = """
			select u.app_user_id, u.email::text as email, p.first_name, p.last_name, u.user_type::text as user_type,
			       s.code as status, u.last_login_at, l.locked_until,
			       (select string_agg(r.code, ',' order by r.code) from security.user_role ur
			        join security.role r using (role_id) where ur.app_user_id = u.app_user_id) as roles
			""";

	private static final String USER_FROM = """
			from security.app_user u
			join security.user_status s using (user_status_id)
			left join security.user_profile p using (app_user_id)
			left join security.account_lockout l using (app_user_id)
			""";

	private static final String SEARCH_WHERE = """
			where (cast(:q as text) is null or u.email::text ilike :q or p.first_name ilike :q or p.last_name ilike :q
			       or concat_ws(' ', p.first_name, p.last_name) ilike :q)
			  and (cast(:status as text) is null
			       or (cast(:status as text) = 'locked' and l.locked_until > :now)
			       or (cast(:status as text) <> 'locked' and s.code = cast(:status as text)))
			  and (cast(:role as text) is null or exists (select 1 from security.user_role ur
			       join security.role r using (role_id)
			       where ur.app_user_id = u.app_user_id and r.code = cast(:role as text)))
			""";

	private static final String SEARCH_ORDER = """
			order by case when :sort = 'createdAt,asc' then u.created_at end asc,
			         case when :sort = 'createdAt,desc' then u.created_at end desc,
			         case when :sort = 'email,asc' then u.email::text end asc,
			         case when :sort = 'email,desc' then u.email::text end desc,
			         case when :sort = 'lastLoginAt,asc' then u.last_login_at end asc nulls last,
			         case when :sort = 'lastLoginAt,desc' then u.last_login_at end desc nulls last,
			         u.app_user_id
			limit :size offset :offset
			""";

	private static final String SEARCH_SQL = USER_COLUMNS + USER_FROM + SEARCH_WHERE + SEARCH_ORDER;

	private static final String COUNT_SQL = "select count(*) " + USER_FROM + SEARCH_WHERE;

	private static final String ONE_SQL = USER_COLUMNS + USER_FROM + "where u.app_user_id = :userId";

	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	private static final String AUDIT_SQL = """
			select audit_log_id, app_user_id, module, action, entity_name, entity_id,
			       old_values::text as old_values, new_values::text as new_values, created_at
			from security.audit_log
			where (cast(:module as text) is null or module = cast(:module as text))
			  and (cast(:entityName as text) is null or entity_name = cast(:entityName as text))
			  and (cast(:entityId as text) is null or entity_id = cast(:entityId as text))
			  and (cast(:userId as text) is null or app_user_id = cast(cast(:userId as text) as uuid))
			  and (cast(:from as timestamptz) is null or created_at >= cast(:from as timestamptz))
			  and (cast(:until as timestamptz) is null or created_at < cast(:until as timestamptz))
			  and (cast(:before as bigint) is null or audit_log_id < cast(:before as bigint))
			order by audit_log_id desc
			limit :limit
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final AppUserRepository users;

	private final UserStatusRepository statuses;

	private final UserStatusHistoryRepository statusHistory;

	private final UserRoleRepository userRoles;

	private final RoleRepository roles;

	private final AccountLockoutRepository lockouts;

	private final AuditLogRepository audit;

	private final SessionService sessions;

	private final Clock clock;

	// Muchas dependencias porque la administración toca casi todas las tablas de security
	UserAdminService(NamedParameterJdbcTemplate jdbc, AppUserRepository users, UserStatusRepository statuses,
			UserStatusHistoryRepository statusHistory, UserRoleRepository userRoles, RoleRepository roles,
			AccountLockoutRepository lockouts, AuditLogRepository audit, SessionService sessions, Clock clock) {
		this.jdbc = jdbc;
		this.users = users;
		this.statuses = statuses;
		this.statusHistory = statusHistory;
		this.userRoles = userRoles;
		this.roles = roles;
		this.lockouts = lockouts;
		this.audit = audit;
		this.sessions = sessions;
		this.clock = clock;
	}

	/** Busca por correo o nombre, estado y rol, por páginas. */
	@Transactional(readOnly = true)
	public UserPage search(String query, String status, String role, int page, int size, String sort) {
		String sortKey = sort == null || sort.isBlank() ? "createdAt,desc" : sort.strip();
		if (!SORTS.contains(sortKey)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_sort", "No se puede ordenar así",
					"Ordena por createdAt, email o lastLoginAt, con asc o desc.");
		}
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("q", query == null || query.isBlank() ? null : "%" + escapeLike(query.strip()) + "%", Types.VARCHAR)
			.addValue("status", blankToNull(status), Types.VARCHAR)
			.addValue("role", blankToNull(role), Types.VARCHAR)
			.addValue("now", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
			.addValue("sort", sortKey)
			.addValue("size", size)
			.addValue("offset", (long) page * size);
		List<UserSummaryView> items = jdbc.query(SEARCH_SQL, params, (rs, row) -> summary(rs));
		Long total = jdbc.queryForObject(COUNT_SQL, params, Long.class);
		long totalElements = total == null ? 0 : total;
		return new UserPage(items,
				new UserPage.PageInfo(page, size, totalElements, (totalElements + size - 1) / size));
	}

	/** Un usuario con su versión. 404 si no existe. */
	@Transactional(readOnly = true)
	public UserSummaryView get(UUID userId) {
		List<UserSummaryView> found = jdbc.query(ONE_SQL, new MapSqlParameterSource("userId", userId),
				(rs, row) -> summary(rs));
		if (found.isEmpty()) {
			throw userNotFound();
		}
		return found.get(0);
	}

	/** La versión del usuario, para el ETag. */
	public static String tag(UserSummaryView user) {
		return UserTags.of(user.status(), user.roles());
	}

	/** Cambia el estado y devuelve la versión nueva. */
	@Transactional
	public String changeStatus(UUID adminId, UUID userId, String newStatus, String reason, String ifMatch,
			InetAddress ipAddress) {
		AppUser user = users.findById(userId).orElseThrow(UserAdminService::userNotFound);
		List<String> currentRoles = userRoles.findRoleCodes(userId);
		String current = user.getStatus().getCode();
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta la versión",
					"Envía el encabezado If-Match con el ETag que devolvió GET /users/{userId}.");
		}
		if (!UserTags.of(current, currentRoles).equals(ifMatch)) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Alguien cambió este usuario",
					"Los roles o el estado de este usuario cambiaron mientras los editabas. Vuelve a cargarlo.");
		}
		if (userId.equals(adminId)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "cannot_change_own_status",
					"No puedes cambiar tu propio estado", "Otro administrador debe hacerlo.");
		}
		if (current.equals(newStatus)) {
			return UserTags.of(current, currentRoles);
		}
		if (PENDING_ACTIVATION.equals(current) && !INACTIVE.equals(newStatus)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_status_change",
					"Esa cuenta no está activada", "La persona debe activarla con el código de su correo.");
		}
		if (currentRoles.contains(ADMIN) && ACTIVE.equals(current) && !ACTIVE.equals(newStatus)) {
			roles.lockByCode(ADMIN);
			if (userRoles.countActiveWithRoleExcept(ADMIN, userId) == 0) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "last_admin", "Es el último administrador",
						"Asigna el rol de administrador a otra cuenta activa antes de suspender o desactivar esta.");
			}
		}

		AppUser admin = users.getReferenceById(adminId);
		UserStatus status = statuses.findByCode(newStatus).orElseThrow();
		user.changeStatus(status);
		statusHistory.save(new UserStatusHistory(user, status, admin, reason.strip()));
		if (!ACTIVE.equals(newStatus)) {
			sessions.revokeAll(user, INACTIVE.equals(newStatus) ? SessionRevokeReason.ACCOUNT_DEACTIVATED
					: SessionRevokeReason.ADMIN_ACTION);
		}
		// El motivo queda en el historial; aquí solo los estados, que son códigos del catálogo
		audit.save(new AuditLog(admin, "security", "user.status_change", "app_user", userId.toString(),
				"{\"status\":\"" + current + "\"}", "{\"status\":\"" + newStatus + "\"}", ipAddress));
		return UserTags.of(newStatus, currentRoles);
	}

	/** Quita el bloqueo por intentos fallidos antes de tiempo. Si no estaba bloqueada, no pasa nada. */
	@Transactional
	public void unlock(UUID adminId, UUID userId, InetAddress ipAddress) {
		AppUser user = users.findById(userId).orElseThrow(UserAdminService::userNotFound);
		Instant now = clock.instant();
		AccountLockout lockout = lockouts.findById(userId).orElse(null);
		if (lockout == null || !lockout.isLocked(now)) {
			return;
		}
		String oldValues = "{\"lockedUntil\":\"" + lockout.getLockedUntil() + "\"}";
		lockout.reset();
		audit.save(new AuditLog(users.getReferenceById(adminId), "security", "user.unlock", "app_user",
				user.getId().toString(), oldValues, null, ipAddress));
	}

	/** La auditoría, lo más nuevo primero, por cursor. */
	@Transactional(readOnly = true)
	/** {@code from} y {@code to} son días completos en hora de Colombia, los dos incluidos. */
	public AuditPage auditLog(String module, String entityName, String entityId, UUID userId, LocalDate from,
			LocalDate to, int limit, String after) {
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("module", blankToNull(module), Types.VARCHAR)
			.addValue("entityName", blankToNull(entityName), Types.VARCHAR)
			.addValue("entityId", blankToNull(entityId), Types.VARCHAR)
			.addValue("userId", userId == null ? null : userId.toString(), Types.VARCHAR)
			.addValue("from", from == null ? null : startOf(from), Types.TIMESTAMP_WITH_TIMEZONE)
			.addValue("until", to == null ? null : startOf(to.plusDays(1)), Types.TIMESTAMP_WITH_TIMEZONE)
			.addValue("before", decodeCursor(after), Types.BIGINT)
			.addValue("limit", limit + 1);
		List<AuditRow> rows = jdbc.query(AUDIT_SQL, params,
				(rs, row) -> new AuditRow(rs.getLong("audit_log_id"),
						new AuditEntryView(rs.getObject("app_user_id", UUID.class), rs.getString("module"),
								rs.getString("action"), rs.getString("entity_name"), rs.getString("entity_id"),
								rs.getString("old_values"), rs.getString("new_values"), instant(rs, "created_at"))));
		// Se pide una de más: si llega, hay otra página y el cursor es la última que se muestra
		boolean more = rows.size() > limit;
		List<AuditRow> shown = more ? rows.subList(0, limit) : rows;
		String next = more ? encodeCursor(shown.get(shown.size() - 1).id()) : null;
		return new AuditPage(shown.stream().map(AuditRow::entry).toList(), next);
	}

	private record AuditRow(long id, AuditEntryView entry) {
	}

	private static OffsetDateTime startOf(LocalDate day) {
		return day.atStartOfDay(COLOMBIA).toOffsetDateTime();
	}

	private static UserSummaryView summary(ResultSet rs) throws SQLException {
		String roleCodes = rs.getString("roles");
		return new UserSummaryView(rs.getObject("app_user_id", UUID.class), rs.getString("email"),
				rs.getString("first_name"), rs.getString("last_name"), rs.getString("user_type"),
				rs.getString("status"), roleCodes == null ? List.of() : Arrays.asList(roleCodes.split(",")),
				instant(rs, "last_login_at"), instant(rs, "locked_until"));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

	/** El cursor es el id de la última entrada mostrada, en base64 para que nadie dependa de su forma. */
	private static String encodeCursor(long id) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(Long.toString(id).getBytes(StandardCharsets.UTF_8));
	}

	private static Long decodeCursor(String cursor) {
		if (cursor == null || cursor.isBlank()) {
			return null;
		}
		try {
			return Long.parseLong(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
		}
		catch (IllegalArgumentException ex) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_cursor", "El cursor no sirve",
					"Usa el nextCursor que devolvió la página anterior.");
		}
	}

	/** En ILIKE, % y _ son comodines: se escapan para buscar el texto tal cual. */
	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static ApiException userNotFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe ese usuario",
				"No encontramos el usuario.");
	}

}
