package co.distrialdana.customers.web;

import java.net.InetAddress;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.customers.service.ErpChangeService;
import co.distrialdana.customers.service.ErpChangeService.ErpChangePage;
import co.distrialdana.customers.service.ErpChangeService.Export;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** La lista de cambios para el ERP, para cartera (contracts/06-customers.yaml, HU-CUS-002 CA8). */
@RestController
@RequestMapping("/api/v1/customers/erp-changes")
@PreAuthorize("hasAnyRole('billing', 'admin')")
class ErpChangesController {

	private static final int MAX_PAGE_SIZE = 100;

	private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

	private final ErpChangeService changes;

	ErpChangesController(ErpChangeService changes) {
		this.changes = changes;
	}

	@GetMapping
	ErpChangePage list(@RequestParam(defaultValue = "false") boolean exported,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		return changes.list(exported, page, size);
	}

	@GetMapping("/export")
	ResponseEntity<byte[]> export() {
		Export export = changes.export();
		return ResponseEntity.ok()
			.contentType(CSV)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(export.fileName()).build().toString())
			.body(export.content().getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	@PostMapping("/mark-exported")
	ResponseEntity<Void> markExported(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody MarkExportedRequest request, HttpServletRequest http) {
		changes.markExported(userId(jwt), request.changeIds(), InetAddress.ofLiteral(http.getRemoteAddr()));
		return ResponseEntity.noContent().build();
	}

	private static UUID userId(Jwt jwt) {
		String subject = jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(subject);
	}

}
