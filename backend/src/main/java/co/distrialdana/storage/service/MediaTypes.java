package co.distrialdana.storage.service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * El tipo real de un archivo, por sus primeros bytes y no por la extensión ni por lo que diga el navegador (ADR-011).
 * Solo reconoce los tipos que alguna categoría acepta.
 */
final class MediaTypes {

	static final String WEBP = "image/webp";

	static final String PDF = "application/pdf";

	static final String JPEG = "image/jpeg";

	static final String PNG = "image/png";

	private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

	private static final byte[] PNG_MAGIC = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };

	private static final byte[] JPEG_MAGIC = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };

	private static final byte[] RIFF = "RIFF".getBytes(StandardCharsets.US_ASCII);

	private static final byte[] WEBP_MAGIC = "WEBP".getBytes(StandardCharsets.US_ASCII);

	private MediaTypes() {
	}

	static Optional<String> detect(byte[] content) {
		if (startsWith(content, 0, PDF_MAGIC)) {
			return Optional.of(PDF);
		}
		if (startsWith(content, 0, PNG_MAGIC)) {
			return Optional.of(PNG);
		}
		if (startsWith(content, 0, JPEG_MAGIC)) {
			return Optional.of(JPEG);
		}
		if (startsWith(content, 0, RIFF) && startsWith(content, 8, WEBP_MAGIC)) {
			return Optional.of(WEBP);
		}
		return Optional.empty();
	}

	/** La extensión de la llave del objeto, para que la CDN y quien la baje sepan qué es. */
	static String extension(String mediaType) {
		return switch (mediaType) {
			case WEBP -> ".webp";
			case PDF -> ".pdf";
			case JPEG -> ".jpg";
			case PNG -> ".png";
			default -> "";
		};
	}

	private static boolean startsWith(byte[] content, int offset, byte[] magic) {
		return content.length >= offset + magic.length
				&& Arrays.equals(content, offset, offset + magic.length, magic, 0, magic.length);
	}

}
