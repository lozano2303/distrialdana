package co.distrialdana.erp.api;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.erp.application.ErpImports;
import co.distrialdana.erp.application.ImportStore.ImportRow;
import co.distrialdana.erp.application.ImportStore.Page;
import co.distrialdana.erp.domain.ImportStatus;
import co.distrialdana.erp.domain.Issue;
import co.distrialdana.erp.domain.IssueSeverity;
import co.distrialdana.erp.domain.ReportType;
import co.distrialdana.platform.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Importaciones de los reportes del ERP (07-api/contracts/11-erp-integration.yaml, HU-ERP-001). Solo administración. */
@RestController
@RequestMapping(ErpImportsController.BASE)
@PreAuthorize("hasRole('admin')")
class ErpImportsController {

	static final String BASE = "/api/v1/erp/imports";

	private static final int MAX_PAGE_SIZE = 100;

	private final ErpImports imports;

	ErpImportsController(ErpImports imports) {
		this.imports = imports;
	}

	record StartRequest(@NotNull ReportType reportType, @NotNull UUID fileId, LocalDate cutoffDate) {
	}

	record ImportView(UUID importId, String reportType, String source, String status, String fileName,
			LocalDate cutoffDate, int rowsRead, int rowsLoaded, int rowsWithErrors, int rowsWithWarnings,
			String failureReason, Instant finishedAt, Instant createdAt) {

		static ImportView of(ImportRow row) {
			return new ImportView(row.importId(), row.reportType().name(), row.source(), row.status().name(),
					row.fileName(), row.cutoffDate(), row.rowsRead(), row.rowsLoaded(), row.rowsWithErrors(),
					row.rowsWithWarnings(), row.failureReason(), row.finishedAt(), row.createdAt());
		}

	}

	record IssueView(Integer rowNumber, String severity, String field, String detail) {
	}

	record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	record PageView<T>(List<T> items, PageInfo page) {

		PageView {
			items = List.copyOf(items);
		}

	}

	@PostMapping
	ResponseEntity<ImportView> start(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody StartRequest request) {
		ImportRow row = imports.start(userId(jwt), request.reportType(), request.fileId(), request.cutoffDate());
		return ResponseEntity.status(HttpStatus.ACCEPTED)
			.location(URI.create(BASE + "/" + row.importId()))
			.body(ImportView.of(row));
	}

	@GetMapping
	PageView<ImportView> list(@RequestParam(required = false) ReportType reportType,
			@RequestParam(required = false) ImportStatus status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		requirePage(page, size);
		return view(imports.list(reportType, status, page, size), ImportView::of);
	}

	@GetMapping("/{importId}")
	ImportView get(@PathVariable UUID importId) {
		return ImportView.of(imports.get(importId));
	}

	@GetMapping("/{importId}/issues")
	PageView<IssueView> issues(@PathVariable UUID importId, @RequestParam(required = false) IssueSeverity severity,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
		requirePage(page, size);
		return view(imports.issues(importId, severity, page, size),
				(Issue issue) -> new IssueView(issue.rowNumber(), issue.severity().name(), issue.field(),
						issue.detail()));
	}

	private static <T, V> PageView<V> view(Page<T> page, java.util.function.Function<T, V> mapper) {
		return new PageView<>(page.items().stream().map(mapper).toList(), new PageInfo(page.page(), page.size(),
				page.total(), (page.total() + page.size() - 1) / page.size()));
	}

	private static void requirePage(int page, int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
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
