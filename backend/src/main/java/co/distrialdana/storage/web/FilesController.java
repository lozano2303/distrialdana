package co.distrialdana.storage.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import co.distrialdana.platform.ApiException;
import co.distrialdana.storage.service.FileService;
import co.distrialdana.storage.service.FileViews.ChangesPage;
import co.distrialdana.storage.service.FileViews.DownloadLink;
import co.distrialdana.storage.service.FileViews.StoredFileView;
import co.distrialdana.storage.service.FileViews.Tagged;
import co.distrialdana.storage.service.FileViews.VersionList;
import co.distrialdana.storage.service.FileViews.Viewer;
import jakarta.servlet.http.HttpServletRequest;

/** Rutas de archivos (contracts/02-storage.yaml, HU-STO-001). Todas piden sesión. */
@RestController
@RequestMapping(FilesController.BASE)
class FilesController {

	static final String BASE = "/api/v1/files";

	private static final int MAX_LIMIT = 100;

	private final FileService files;

	FilesController(FileService files) {
		this.files = files;
	}

	@PostMapping(path = "/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<StoredFileView> upload(Authentication auth, @RequestPart("file") MultipartFile file,
			@RequestParam String category, HttpServletRequest http) {
		Tagged uploaded = files.upload(viewer(auth), category, file.getOriginalFilename(), bytes(file), ip(http));
		return ResponseEntity.created(URI.create(BASE + "/" + uploaded.file().fileId()))
			.eTag(uploaded.tag())
			.body(uploaded.file());
	}

	@GetMapping("/{fileId}")
	ResponseEntity<StoredFileView> get(Authentication auth, @PathVariable UUID fileId) {
		Tagged file = files.get(fileId, viewer(auth));
		return ResponseEntity.ok().eTag(file.tag()).body(file.file());
	}

	@GetMapping("/{fileId}/versions")
	VersionList versions(Authentication auth, @PathVariable UUID fileId) {
		return files.versions(fileId, viewer(auth));
	}

	@PostMapping(path = "/{fileId}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<StoredFileView> replace(Authentication auth, @PathVariable UUID fileId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestPart("file") MultipartFile file, HttpServletRequest http) {
		Tagged replaced = files.replace(viewer(auth), fileId, bytes(file), ifMatch, ip(http));
		return ResponseEntity.status(HttpStatus.CREATED).eTag(replaced.tag()).body(replaced.file());
	}

	@PostMapping("/{fileId}/download-link")
	DownloadLink downloadLink(Authentication auth, @PathVariable UUID fileId) {
		return files.downloadLink(fileId, viewer(auth));
	}

	@GetMapping("/changes")
	@PreAuthorize("hasAnyRole('admin', 'sales_advisor', 'merchandiser')")
	ChangesPage changes(@RequestParam Instant since, @RequestParam(required = false) String category,
			@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String after) {
		if (limit < 1 || limit > MAX_LIMIT) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"limit va de 1 a 100.");
		}
		return files.changes(since, category, limit, after);
	}

	private static Viewer viewer(Authentication auth) {
		Set<String> roles = auth.getAuthorities()
			.stream()
			.map(GrantedAuthority::getAuthority)
			.filter(authority -> authority.startsWith("ROLE_"))
			.map(authority -> authority.substring("ROLE_".length()))
			.collect(Collectors.toSet());
		return new Viewer(UUID.fromString(auth.getName()), roles);
	}

	private static byte[] bytes(MultipartFile file) {
		try {
			return file.getBytes();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("No se pudo leer el archivo subido", ex);
		}
	}

	private static InetAddress ip(HttpServletRequest http) {
		return InetAddress.ofLiteral(http.getRemoteAddr());
	}

}
