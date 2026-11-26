package co.distrialdana.security.web;

import java.time.Duration;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.security.service.LegalDocumentService;
import co.distrialdana.security.service.LegalDocumentView;

/** Documentos legales vigentes. Pública: la web los muestra antes de registrarse o de entrar con Google. */
@RestController
@RequestMapping("/api/v1/security/legal-documents")
class LegalDocumentController {

	/** Casi nunca cambian y los ven todos los que se registran. */
	private static final Duration CACHE = Duration.ofMinutes(5);

	private final LegalDocumentService documents;

	LegalDocumentController(LegalDocumentService documents) {
		this.documents = documents;
	}

	@GetMapping("/current")
	ResponseEntity<LegalDocumentsResponse> current() {
		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(CACHE).cachePublic())
			.body(new LegalDocumentsResponse(documents.current()));
	}

	record LegalDocumentsResponse(List<LegalDocumentView> items) {

		LegalDocumentsResponse {
			items = List.copyOf(items);
		}

	}

}
