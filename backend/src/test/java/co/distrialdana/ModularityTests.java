package co.distrialdana;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import org.jmolecules.archunit.HexagonalVerificationOptions;
import org.jmolecules.archunit.JMoleculesArchitectureRules;
import org.jmolecules.archunit.JMoleculesArchitectureRules.VerificationDepth;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

class ModularityTests {

	private final ApplicationModules modules = ApplicationModules.of(BackendApplication.class);

	private final JavaClasses classes = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("co.distrialdana");

	@Test
	void modulesRespectTheirBoundaries() {
		modules.verify();
	}

	/**
	 * ADR-018: en los módulos hexagonales las dependencias van hacia adentro. El dominio y los casos de uso no conocen
	 * los adaptadores; los adaptadores sí pueden usar los valores del dominio (LENIENT), como el tipo de reporte.
	 */
	@Test
	void hexagonalModulesPointInwards() {
		JMoleculesArchitectureRules
			.ensureHexagonal(HexagonalVerificationOptions.defaults().withDepth(VerificationDepth.LENIENT))
			.check(classes);
	}

	/** ADR-018: el dominio no conoce Spring ni JPA, así que sus reglas se prueban sin base de datos. */
	@Test
	void theDomainKnowsNoFramework() {
		noClasses().that()
			.resideInAPackage("co.distrialdana..domain..")
			.should()
			.dependOnClassesThat()
			.resideInAnyPackage("org.springframework..", "jakarta.persistence..", "org.dhatim..")
			.check(classes);
	}

}
