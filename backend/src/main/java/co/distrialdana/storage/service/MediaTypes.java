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

	static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private static final byte[] ZIP_MAGIC = { 'P', 'K', 3, 4 };

	/** Nombres que un .xlsx siempre trae. En un ZIP los nombres van sin comprimir: se buscan sin descomprimir nada. */
	private static final byte[] XLSX_TYPES = "[Content_Types].xml".getBytes(StandardCharsets.US_ASCII);

	private static final byte[] XLSX_WORKBOOK = "xl/workbook.xml".getBytes(StandardCharsets.US_ASCII);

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
		// Un ZIP cualquiera no se acepta: solo el que trae lo que trae un libro de Excel
		if (startsWith(content, 0, ZIP_MAGIC) && contains(content, XLSX_TYPES) && contains(content, XLSX_WORKBOOK)) {
			return Optional.of(XLSX);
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
			case XLSX -> ".xlsx";
			default -> "";
		};
	}

	private static boolean contains(byte[] content, byte[] part) {
		for (int i = 0; i + part.length <= content.length; i++) {
			if (startsWith(content, i, part)) {
				return true;
			}
		}
		return false;
	}

	private static boolean startsWith(byte[] content, int offset, byte[] magic) {
		return content.length >= offset + magic.length
				&& Arrays.equals(content, offset, offset + magic.length, magic, 0, magic.length);
	}

}
