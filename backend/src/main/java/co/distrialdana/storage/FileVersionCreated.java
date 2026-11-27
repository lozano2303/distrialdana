package co.distrialdana.storage;

import java.util.UUID;

/**
 * Se subió o se reemplazó un archivo (02-domain/domain-events.md). Lo escuchará Catálogo para avisar al catálogo sin
 * internet que hay algo nuevo para bajar.
 */
public record FileVersionCreated(UUID fileId, String category, int versionNumber, String contentHash) {
}
