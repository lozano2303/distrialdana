package co.distrialdana;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Los nombres no se repiten sin importar mayúsculas (hallazgo B-02 de la revisión técnica). Los servicios ya lo
 * revisan, pero dos peticiones a la vez se les pasan: la base tiene que rechazar la segunda. Con B-01, eso responde
 * 409 en la API.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
class CaseInsensitiveNamesTests {

	@Autowired
	private JdbcTemplate jdbc;

	private String name;

	private short line;

	@BeforeEach
	void setUp() {
		name = "Prueba " + UUID.randomUUID().toString().substring(0, 8);
		line = jdbc.queryForObject("select product_line_id from catalog.product_line order by product_line_id limit 1",
				Short.class);
	}

	private String shouted() {
		return name.toUpperCase(Locale.ROOT);
	}

	private long insert(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	@Test
	void partner() {
		String sql = "insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id";
		insert(sql, line, name);
		assertThatThrownBy(() -> insert(sql, line, shouted())).isInstanceOf(DuplicateKeyException.class);
	}

	@Test
	void brandInsideItsPartner() {
		long partner = insert("insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id",
				line, name);
		String sql = "insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id";
		insert(sql, partner, name);
		assertThatThrownBy(() -> insert(sql, partner, shouted())).isInstanceOf(DuplicateKeyException.class);
	}

	@Test
	void categoryInsideItsLine() {
		String sql = "insert into catalog.category (product_line_id, name) values (?, ?) returning category_id";
		insert(sql, line, name);
		assertThatThrownBy(() -> insert(sql, line, shouted())).isInstanceOf(DuplicateKeyException.class);
	}

	@Test
	void segmentInsideItsCategory() {
		long category = insert(
				"insert into catalog.category (product_line_id, name) values (?, ?) returning category_id", line, name);
		String sql = "insert into catalog.segment (category_id, name) values (?, ?) returning segment_id";
		insert(sql, category, name);
		assertThatThrownBy(() -> insert(sql, category, shouted())).isInstanceOf(DuplicateKeyException.class);
	}

	@Test
	void agency() {
		short municipality = jdbc.queryForObject(
				"select municipality_id from locations.municipality order by municipality_id limit 1", Short.class);
		String sql = "insert into locations.agency (name, municipality_id) values (?, ?) returning agency_id";
		insert(sql, name, municipality);
		assertThatThrownBy(() -> insert(sql, shouted(), municipality)).isInstanceOf(DuplicateKeyException.class);
	}

}
