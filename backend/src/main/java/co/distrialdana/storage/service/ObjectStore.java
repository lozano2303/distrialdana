package co.distrialdana.storage.service;

import java.net.URI;
import java.time.Duration;

/** Guarda y entrega el contenido de los archivos. El resto del módulo no sabe qué servicio hay detrás (ADR-011). */
public interface ObjectStore {

	/** Guarda el contenido. Si {@code publicContent}, la CDN lo puede guardar sin vencimiento: su llave lleva la huella. */
	void put(String bucket, String key, byte[] content, String mediaType, boolean publicContent);

	/** Un enlace firmado que vence en {@code ttl}, para bajar el archivo con su nombre original. */
	URI signedDownload(String bucket, String key, Duration ttl, String downloadName);

}
