package co.distrialdana.storage.service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * El contenido en un servicio compatible con S3: RustFS en local, pruebas y el VPS (ADR-011). Crea los dos buckets la
 * primera vez que se usan; el público queda de lectura para todos, el privado no.
 */
@Component
@EnableConfigurationProperties(StorageProperties.class)
class S3ObjectStore implements ObjectStore, DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(S3ObjectStore.class);

	/** Las llaves públicas llevan la huella: si el contenido cambia, cambia la llave, así que no vence nunca. */
	private static final String IMMUTABLE = "public, max-age=31536000, immutable";

	private final StorageProperties properties;

	private final S3Client s3;

	private final S3Presigner presigner;

	private volatile boolean bucketsReady;

	S3ObjectStore(StorageProperties properties) {
		this.properties = properties;
		// Las llaves se revisan al usarlas: sin ellas la aplicación arranca, pero no sube ni entrega archivos
		AwsCredentialsProvider credentials = () -> AwsBasicCredentials
			.create(nonBlank(properties.accessKey(), "access-key"), nonBlank(properties.secretKey(), "secret-key"));
		S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();
		Region region = Region.of(properties.region());
		this.s3 = S3Client.builder()
			.endpointOverride(properties.endpoint())
			.region(region)
			.credentialsProvider(credentials)
			.serviceConfiguration(pathStyle)
			// Las sumas de verificación nuevas del SDK solo cuando la operación las pide: no todos los servicios S3 las aceptan
			.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
			.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
			.httpClient(UrlConnectionHttpClient.create())
			.build();
		this.presigner = S3Presigner.builder()
			.endpointOverride(properties.signedUrlEndpoint())
			.region(region)
			.credentialsProvider(credentials)
			.serviceConfiguration(pathStyle)
			.build();
	}

	@Override
	public void put(String bucket, String key, byte[] content, String mediaType, boolean publicContent) {
		ensureBuckets();
		s3.putObject(request -> {
			request.bucket(bucket).key(key).contentType(mediaType).contentLength((long) content.length);
			if (publicContent) {
				request.cacheControl(IMMUTABLE);
			}
		}, RequestBody.fromBytes(content));
	}

	@Override
	public byte[] get(String bucket, String key) {
		return s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray();
	}

	@Override
	public void delete(String bucket, String key) {
		s3.deleteObject(request -> request.bucket(bucket).key(key));
	}

	@Override
	public URI signedDownload(String bucket, String key, Duration ttl, String downloadName) {
		String disposition = "attachment; filename=\"" + asciiName(downloadName) + "\"; filename*=UTF-8''"
				+ UriUtils.encode(downloadName, StandardCharsets.UTF_8);
		return URI.create(presigner
			.presignGetObject(presign -> presign.signatureDuration(ttl)
				.getObjectRequest(get -> get.bucket(bucket).key(key).responseContentDisposition(disposition)))
			.url()
			.toString());
	}

	private void ensureBuckets() {
		if (bucketsReady) {
			return;
		}
		synchronized (this) {
			if (bucketsReady) {
				return;
			}
			ensureBucket(properties.privateBucket());
			ensureBucket(properties.publicBucket());
			s3.putBucketPolicy(policy -> policy.bucket(properties.publicBucket())
				.policy(publicReadPolicy(properties.publicBucket())));
			bucketsReady = true;
		}
	}

	private void ensureBucket(String bucket) {
		try {
			s3.headBucket(head -> head.bucket(bucket));
		}
		catch (NoSuchBucketException ex) {
			s3.createBucket(create -> create.bucket(bucket));
			log.info("Bucket {} creado", bucket);
		}
	}

	/** Cualquiera puede leer los objetos del bucket público; nadie más que la API escribe. */
	static String publicReadPolicy(String bucket) {
		return "{\"Version\": \"2012-10-17\", \"Statement\": [{\"Effect\": \"Allow\", \"Principal\": {\"AWS\": [\"*\"]}, "
				+ "\"Action\": [\"s3:GetObject\"], \"Resource\": [\"arn:aws:s3:::" + bucket + "/*\"]}]}";
	}

	/** Para los navegadores viejos: el nombre sin tildes ni comillas. */
	static String asciiName(String name) {
		String plain = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.replaceAll("[^A-Za-z0-9._ -]", "_");
		return plain.isBlank() ? "archivo" : plain;
	}

	private static String nonBlank(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Falta distrialdana.storage." + name + " (10-devops/environments.md)");
		}
		return value;
	}

	@Override
	public void destroy() {
		presigner.close();
		s3.close();
	}

}
