package co.distrialdana.storage;

import java.net.InetAddress;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import co.distrialdana.storage.service.FileService;

/**
 * Los archivos para los demás módulos (Catálogo, Atención, Compras). Un archivo subido queda huérfano hasta que su
 * módulo dueño lo confirma con {@link #attach}; sin eso, la limpieza nocturna lo borra a las 24 horas.
 */
@Service
public class StoredFiles {

	private final FileService files;

	StoredFiles(FileService files) {
		this.files = files;
	}

	/**
	 * Confirma que el archivo se usa, por ejemplo como imagen de un producto. Responde 422 file_not_usable si no existe,
	 * es de otra categoría o ya se retiró.
	 */
	public void attach(UUID fileId, String category) {
		files.attach(fileId, category);
	}

	/** Lo que el módulo dueño sabe de un archivo suyo: su nombre, su huella (SHA-256) y si ya lo confirmó. */
	public record OwnedFile(UUID fileId, String originalName, String contentHash, boolean attached) {
	}

	/** El archivo de esa categoría, si existe, no se retiró y todavía tiene contenido. */
	public Optional<OwnedFile> owned(UUID fileId, String category) {
		return files.owned(fileId, category)
			.map(file -> new OwnedFile(file.fileId(), file.originalName(), file.contentHash(), file.attached()));
	}

	/** El contenido del archivo, para que lo lea su módulo dueño. 422 file_not_usable si ya no está. */
	public byte[] content(UUID fileId) {
		return files.content(fileId);
	}

	/** El archivo deja de usarse. Sus registros se conservan. */
	public void remove(UUID fileId, UUID removedBy, InetAddress ipAddress) {
		files.remove(fileId, removedBy, ipAddress);
	}

	/** La URL pública de una imagen del catálogo, para mostrarla con el producto. */
	public Optional<String> publicUrl(UUID fileId) {
		return files.publicUrl(fileId);
	}

	/** Las URL públicas de varias imágenes a la vez; las que no son públicas no salen en el mapa. */
	public Map<UUID, String> publicUrls(Collection<UUID> fileIds) {
		return files.publicUrls(fileIds);
	}

}
