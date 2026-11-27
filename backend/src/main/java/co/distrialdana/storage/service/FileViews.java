package co.distrialdana.storage.service;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Lo que devuelven las rutas de archivos (contracts/02-storage.yaml). */
public final class FileViews {

	private FileViews() {
	}

	/** Quién pide: su id y sus roles, tal como vienen en el token. */
	public record Viewer(UUID userId, Set<String> roles) {

		public Viewer {
			roles = Set.copyOf(roles);
		}

		boolean hasAny(Set<String> wanted) {
			return roles.stream().anyMatch(wanted::contains);
		}

	}

	public record FileVersionView(int versionNumber, String mediaType, long sizeBytes, String contentHash,
			boolean contentAvailable, Instant createdAt) {
	}

	public record StoredFileView(UUID fileId, String category, String originalName, boolean attached,
			FileVersionView currentVersion, String publicUrl, Instant removedAt, Instant createdAt) {
	}

	/** Un archivo con su ETag, que sale de su versión para el bloqueo optimista. */
	public record Tagged(StoredFileView file, String tag) {
	}

	public record VersionList(List<FileVersionView> items) {

		public VersionList {
			items = List.copyOf(items);
		}

	}

	public record DownloadLink(URI url, Instant expiresAt) {
	}

	public record FileChangeView(UUID fileId, String action, Integer versionNumber, String contentHash,
			String publicUrl, Instant changedAt) {
	}

	/** Una página de cambios. {@code nextCursor} es null cuando no hay más. */
	public record ChangesPage(List<FileChangeView> items, String nextCursor) {

		public ChangesPage {
			items = List.copyOf(items);
		}

	}

}
