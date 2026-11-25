package co.distrialdana;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
// En las pruebas sí se migra, para que Hibernate valide contra el esquema real
@SpringBootTest(properties = "spring.flyway.enabled=true")
class BackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
