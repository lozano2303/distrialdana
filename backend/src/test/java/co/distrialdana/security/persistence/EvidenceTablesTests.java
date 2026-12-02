package co.distrialdana.security.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import co.distrialdana.TestcontainersConfiguration;

/**
 * La evidencia nunca se borra ni se cambia (hallazgo D-01 de la revisión técnica): audit_log, user_status_history y
 * policy_acceptance solo aceptan INSERT, sin importar qué usuario de la base lo intente. Sin @Transactional: cada
 * sentencia que falla deshace solo la suya.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
class EvidenceTablesTests {

	@Autowired
	private JdbcTemplate jdbc;

	@ParameterizedTest(name = "{1} en {0}")
	@CsvSource({ "audit_log, update security.audit_log set action = 'cambiada'",
			"audit_log, delete from security.audit_log", "audit_log, truncate security.audit_log",
			"user_status_history, update security.user_status_history set reason = 'cambiada'",
			"user_status_history, delete from security.user_status_history",
			"user_status_history, truncate security.user_status_history cascade",
			"policy_acceptance, update security.policy_acceptance set user_agent = 'cambiado'",
			"policy_acceptance, delete from security.policy_acceptance",
			"policy_acceptance, truncate security.policy_acceptance cascade" })
	void evidenceOnlyAcceptsInserts(String table, String statement) {
		assertThatThrownBy(() -> jdbc.execute(statement)).isInstanceOf(DataAccessException.class)
			.hasStackTraceContaining("es evidencia");
	}

	@Test
	void anAuditEntryStaysAsItWasWritten() {
		String entityId = UUID.randomUUID().toString();
		Long id = jdbc.queryForObject("""
				insert into security.audit_log (module, action, entity_name, entity_id, new_values)
				values ('security', 'role_assigned', 'app_user', ?, '{"role": "admin"}')
				returning audit_log_id
				""", Long.class, entityId);

		assertThatThrownBy(() -> jdbc.update("update security.audit_log set action = 'otra' where audit_log_id = ?", id))
			.isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.update("delete from security.audit_log where audit_log_id = ?", id))
			.isInstanceOf(DataAccessException.class);

		assertThat(jdbc.queryForObject("select action from security.audit_log where audit_log_id = ?", String.class,
				id))
			.isEqualTo("role_assigned");
	}

}
