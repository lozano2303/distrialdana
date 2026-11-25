package co.distrialdana.security;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import co.distrialdana.MutableClock;
import co.distrialdana.security.persistence.LegalDocument;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.LegalDocumentType;

/** Lo que comparten las pruebas del registro: el reloj ajustable y los documentos legales vigentes. */
public final class SecurityTestSupport {

	public static final Instant EFFECTIVE_FROM = Instant.parse("2026-01-01T00:00:00Z");

	private SecurityTestSupport() {
	}

	/** Crea una versión vigente de cada documento legal, si todavía no hay. Devuelve sus ids. */
	public static Set<Long> currentDocuments(LegalDocumentRepository documents) {
		List<LegalDocument> current = documents.findCurrent(Instant.now());
		if (current.isEmpty()) {
			current = List.of(
					documents.save(new LegalDocument(LegalDocumentType.PRIVACY_POLICY, "1.0", "Política de datos",
							"https://example.com/legal/politica-1.0", EFFECTIVE_FROM)),
					documents.save(new LegalDocument(LegalDocumentType.DATA_PROCESSING_CONSENT, "1.0",
							"Autorización de datos", "https://example.com/legal/autorizacion-1.0", EFFECTIVE_FROM)),
					documents.save(new LegalDocument(LegalDocumentType.TERMS_OF_SERVICE, "1.0", "Términos",
							"https://example.com/legal/terminos-1.0", EFFECTIVE_FROM)));
		}
		return current.stream().map(LegalDocument::getId).collect(Collectors.toSet());
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class ClockConfig {

		@Bean
		@Primary
		MutableClock testClock() {
			return new MutableClock(Instant.now());
		}

	}

}
