package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class RoleAssignmentServiceTests {

	private static final InetAddress IP = InetAddress.ofLiteral("203.0.113.7");

	@Autowired
	private RoleAssignmentService assignments;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private UserRoleRepository userRoles;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID createUser(UserType type, String status, String... roleCodes) {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode(status).orElseThrow(), type,
					"roles-" + UUID.randomUUID() + "@example.com"));
			for (String code : roleCodes) {
				userRoles.save(new UserRole(user, roles.findByCode(code).orElseThrow(), null));
			}
			return user.getId();
		});
	}

	private ApiException failure(Runnable action) {
		try {
			action.run();
		}
		catch (ApiException ex) {
			return ex;
		}
		throw new AssertionError("Se esperaba un error");
	}

	/** Quita el rol de administrador a todas las cuentas activas menos a las indicadas. */
	private void onlyTheseAreAdmins(UUID... keep) {
		List<UUID> kept = List.of(keep);
		jdbc.queryForList("""
				select ur.app_user_id from security.user_role ur join security.role r using (role_id)
				where r.code = 'admin'
				""", UUID.class).stream().filter(id -> !kept.contains(id)).forEach(id -> jdbc.update("""
				delete from security.user_role
				where app_user_id = ? and role_id = (select role_id from security.role where code = 'admin')
				""", id));
	}

	@Test
	void theRolesAreReplacedAndAudited() {
		UUID admin = createUser(UserType.INTERNAL, "active", "admin");
		UUID advisor = createUser(UserType.INTERNAL, "active", "sales_advisor");

		String tag = assignments.replaceRoles(admin, advisor, List.of("billing", "treasury", "billing"), null, IP);

		assertThat(userRoles.findRoleCodes(advisor)).containsExactly("billing", "treasury");
		assertThat(jdbc.queryForList("select assigned_by from security.user_role where app_user_id = ?", UUID.class,
				advisor)).containsOnly(admin);
		Map<String, Object> row = jdbc.queryForMap("""
				select app_user_id, action, entity_name, old_values::text as old_values, new_values::text as new_values,
				       host(ip_address) as ip
				from security.audit_log where entity_id = ?
				""", advisor.toString());
		assertThat(row).containsEntry("app_user_id", admin)
			.containsEntry("action", "user_role.update")
			.containsEntry("entity_name", "app_user")
			.containsEntry("old_values", "{\"roles\": [\"sales_advisor\"]}")
			.containsEntry("new_values", "{\"roles\": [\"billing\", \"treasury\"]}")
			.containsEntry("ip", "203.0.113.7");
		assertThat(tag).startsWith("\"").endsWith("\"");
	}

	@Test
	void sameRolesChangeNothing() {
		UUID admin = createUser(UserType.INTERNAL, "active", "admin");
		UUID advisor = createUser(UserType.INTERNAL, "active", "sales_advisor");

		String first = assignments.replaceRoles(admin, advisor, List.of("sales_advisor"), null, IP);
		String second = assignments.replaceRoles(admin, advisor, List.of("sales_advisor"), first, IP);

		assertThat(second).isEqualTo(first);
		assertThat(jdbc.queryForObject("select count(*) from security.audit_log where entity_id = ?", Long.class,
				advisor.toString())).isZero();
	}

	@Test
	void anOldVersionIsRejected() {
		UUID admin = createUser(UserType.INTERNAL, "active", "admin");
		UUID advisor = createUser(UserType.INTERNAL, "active", "sales_advisor");
		String seen = assignments.replaceRoles(admin, advisor, List.of("sales_advisor"), null, IP);
		assignments.replaceRoles(admin, advisor, List.of("billing"), seen, IP);

		ApiException stale = failure(() -> assignments.replaceRoles(admin, advisor, List.of("treasury"), seen, IP));

		assertThat(stale.getCode()).isEqualTo("precondition_failed");
		assertThat(userRoles.findRoleCodes(advisor)).containsExactly("billing");
	}

	@Test
	void eachRoleOnlyFitsItsUserType() {
		UUID admin = createUser(UserType.INTERNAL, "active", "admin");
		UUID customer = createUser(UserType.CUSTOMER, "active", "customer");
		UUID advisor = createUser(UserType.INTERNAL, "active", "sales_advisor");

		assertThat(failure(() -> assignments.replaceRoles(admin, customer, List.of("admin"), null, IP)).getCode())
			.isEqualTo("role_not_allowed");
		assertThat(failure(() -> assignments.replaceRoles(admin, advisor, List.of("customer"), null, IP)).getCode())
			.isEqualTo("role_not_allowed");
		assertThat(failure(() -> assignments.replaceRoles(admin, advisor, List.of("jefe"), null, IP)).getCode())
			.isEqualTo("unknown_role");
		assertThat(failure(() -> assignments.replaceRoles(admin, UUID.randomUUID(), List.of("billing"), null, IP))
			.getCode()).isEqualTo("not_found");
		assertThat(userRoles.findRoleCodes(customer)).containsExactly("customer");
	}

	@Test
	void theLastActiveAdminKeepsTheRole() {
		UUID admin = createUser(UserType.INTERNAL, "active", "admin");
		UUID suspended = createUser(UserType.INTERNAL, "suspended", "admin");
		onlyTheseAreAdmins(admin, suspended);

		// La suspendida no cuenta: no puede entrar a administrar
		ApiException last = failure(() -> assignments.replaceRoles(admin, admin, List.of("billing"), null, IP));
		assertThat(last.getCode()).isEqualTo("last_admin");
		assertThat(userRoles.findRoleCodes(admin)).containsExactly("admin");

		UUID other = createUser(UserType.INTERNAL, "active", "billing");
		assignments.replaceRoles(admin, other, List.of("admin", "billing"), null, IP);
		assignments.replaceRoles(admin, admin, List.of("billing"), null, IP);
		assertThat(userRoles.findRoleCodes(admin)).containsExactly("billing");
	}

	@Test
	void theCatalogListsEveryRole() {
		assertThat(assignments.catalog()).hasSize(7)
			.first()
			.isEqualTo(new RoleView("admin", "Administrador",
					"Gestiona usuarios, roles y configuración, e importa los datos del ERP", "internal", List.of()));
	}

}
