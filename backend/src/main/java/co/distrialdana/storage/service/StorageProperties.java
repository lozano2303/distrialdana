package co.distrialdana.storage.service;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Dónde se guarda el contenido de los archivos (ADR-011): un servicio compatible con S3.
 *
 * @param endpoint por donde la API habla con el servicio
 * @param signedUrlEndpoint por donde el navegador baja un documento privado: los enlaces firmados incluyen el
 * servidor, así que debe ser una dirección que el navegador alcance. Si no se da, el mismo endpoint
 * @param publicUrl dónde se ven las imágenes del bucket público; en producción, la CDN
 */
@ConfigurationProperties("distrialdana.storage")
public record StorageProperties(URI endpoint, URI signedUrlEndpoint, String region, String accessKey,
		String secretKey, String publicBucket, String privateBucket, String publicUrl, Duration downloadLinkTtl) {

	public StorageProperties {
		if (signedUrlEndpoint == null) {
			signedUrlEndpoint = endpoint;
		}
		if (downloadLinkTtl == null) {
			downloadLinkTtl = Duration.ofMinutes(5);
		}
	}

	@Override
	public String toString() {
		// Las llaves nunca salen en un registro
		return "StorageProperties[endpoint=" + endpoint + ", publicBucket=" + publicBucket + ", privateBucket="
				+ privateBucket + "]";
	}

}
