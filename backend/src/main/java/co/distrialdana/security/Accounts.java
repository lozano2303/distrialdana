package co.distrialdana.security;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;

/** Lo que los demás módulos pueden saber de una cuenta, sin leer las tablas de security. */
@Service
public class Accounts {

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final NamedParameterJdbcTemplate jdbc;

	Accounts(AppUserRepository users, UserProfileRepository profiles, NamedParameterJdbcTemplate jdbc) {
		this.users = users;
		this.profiles = profiles;
		this.jdbc = jdbc;
	}

	/** Una persona del personal: cuenta interna y activa, con sus roles. {@code name} es null si no tiene perfil. */
	public record StaffMember(UUID userId, String email, String name, List<String> roles) {

		public StaffMember {
			roles = List.copyOf(roles);
		}

	}

	private static final String ACTIVE_STAFF = """
			from security.app_user u
			join security.user_status st using (user_status_id)
			where u.user_type = 'internal' and st.code = 'active'""";

	/** De esas cuentas, las internas y activas, por correo; las demás no salen. */
	@Transactional(readOnly = true)
	public List<StaffMember> staff(Collection<UUID> userIds) {
		if (userIds.isEmpty()) {
			return List.of();
		}
		Map<UUID, StaffMember> found = new LinkedHashMap<>();
		jdbc.query("""
				select u.app_user_id, u.email::text as email,
				       nullif(trim(coalesce(p.first_name, '') || ' ' || coalesce(p.last_name, '')), '') as name,
				       coalesce(array_agg(r.code order by r.code) filter (where r.code is not null), '{}') as roles
				from security.app_user u
				join security.user_status st using (user_status_id)
				left join security.user_profile p using (app_user_id)
				left join security.user_role ur using (app_user_id)
				left join security.role r using (role_id)
				where u.user_type = 'internal' and st.code = 'active' and u.app_user_id in (:ids)
				group by u.app_user_id, u.email, p.first_name, p.last_name
				order by u.email""", new MapSqlParameterSource("ids", Set.copyOf(userIds)), row -> {
			UUID id = row.getObject("app_user_id", UUID.class);
			found.put(id, new StaffMember(id, row.getString("email"), row.getString("name"),
					List.of((String[]) row.getArray("roles").getArray())));
		});
		return List.copyOf(found.values());
	}

	/** El nombre de esas cuentas, aunque ya estén inactivas, para decir quién hizo algo. Las que no tienen perfil no salen. */
	@Transactional(readOnly = true)
	public Map<UUID, String> names(Collection<UUID> userIds) {
		if (userIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, String> names = new LinkedHashMap<>();
		jdbc.query("""
				select app_user_id, trim(first_name || ' ' || last_name) as name from security.user_profile
				where app_user_id in (:ids)""", new MapSqlParameterSource("ids", Set.copyOf(userIds)), row -> {
			names.put(row.getObject("app_user_id", UUID.class), row.getString("name"));
		});
		return names;
	}

	/** Las cuentas internas y activas que tienen alguno de esos roles. */
	@Transactional(readOnly = true)
	public Set<UUID> staffWithAnyRole(Collection<String> roles) {
		if (roles.isEmpty()) {
			return Set.of();
		}
		return new TreeSet<>(jdbc.queryForList("select distinct u.app_user_id " + ACTIVE_STAFF + """
				 and exists (select 1 from security.user_role ur join security.role r using (role_id)
				             where ur.app_user_id = u.app_user_id and r.code in (:roles))""",
				new MapSqlParameterSource("roles", Set.copyOf(roles)), UUID.class));
	}

	/** A dónde escribirle a una persona. {@code firstName} es vacío si todavía no tiene perfil. */
	public record Contact(String email, String firstName) {
	}

	/** El correo y el nombre de una cuenta; vacío si no existe o ya está inactiva. */
	@Transactional(readOnly = true)
	public Optional<Contact> contactOf(UUID userId) {
		return users.findById(userId)
			.filter(user -> !"inactive".equals(user.getStatus().getCode()))
			.map(user -> new Contact(user.getEmail(),
					profiles.findById(userId).map(UserProfile::getFirstName).orElse("")));
	}

}
