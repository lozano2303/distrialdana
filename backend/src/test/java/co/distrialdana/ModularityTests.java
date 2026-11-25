package co.distrialdana;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTests {

	private final ApplicationModules modules = ApplicationModules.of(BackendApplication.class);

	@Test
	void modulesRespectTheirBoundaries() {
		modules.verify();
	}

}
