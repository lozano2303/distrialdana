package co.distrialdana.security.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
@Transactional
class AppUserPersistenceTests {

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void savesAUserWithAVersion7IdAndTheEnumAsInTheDatabase() {
		UserStatus active = statuses.findByCode("active").orElseThrow();

		AppUser saved = users.saveAndFlush(new AppUser(active, UserType.INTERNAL, "Persona@Example.com"));

		assertThat(saved.getId().version()).isEqualTo(7);
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(saved.getUpdatedAt()).isNotNull();
		assertThat(jdbc.queryForObject("select user_type::text from security.app_user where app_user_id = ?",
				String.class, saved.getId())).isEqualTo("internal");
	}

	@Test
	void findsTheEmailWithoutCaringAboutCase() {
		UserStatus active = statuses.findByCode("active").orElseThrow();
		users.saveAndFlush(new AppUser(active, UserType.CUSTOMER, "Tendero@Example.com"));

		AppUser found = users.findByEmail("tendero@example.com").orElseThrow();

		assertThat(found.getUserType()).isEqualTo(UserType.CUSTOMER);
		assertThat(found.getStatus().getName()).isEqualTo("Activo");
	}

}
