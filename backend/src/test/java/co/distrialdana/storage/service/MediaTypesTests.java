package co.distrialdana.storage.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class MediaTypesTests {

	static final byte[] WEBP = bytes("RIFF\u0024\u0000\u0000\u0000WEBPVP8 contenido de prueba");

	static final byte[] PDF = bytes("%PDF-1.7\n% documento de prueba\n%%EOF");

	static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13 };

	static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16 };

	static byte[] zip(String... names) {
		try (var out = new java.io.ByteArrayOutputStream(); var zip = new java.util.zip.ZipOutputStream(out)) {
			for (String name : names) {
				zip.putNextEntry(new java.util.zip.ZipEntry(name));
				zip.write(bytes("<x/>"));
				zip.closeEntry();
			}
			zip.finish();
			return out.toByteArray();
		}
		catch (java.io.IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	static byte[] bytes(String value) {
		return value.getBytes(StandardCharsets.ISO_8859_1);
	}

	@Test
	void theTypeComesFromTheContent() {
		assertThat(MediaTypes.detect(WEBP)).hasValue("image/webp");
		assertThat(MediaTypes.detect(PDF)).hasValue("application/pdf");
		assertThat(MediaTypes.detect(PNG)).hasValue("image/png");
		assertThat(MediaTypes.detect(JPEG)).hasValue("image/jpeg");
		// Un .xlsx es un ZIP con un libro de Excel; un ZIP cualquiera o un texto no se reconocen
		assertThat(MediaTypes.detect(zip("[Content_Types].xml", "xl/workbook.xml")))
			.hasValue("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
		assertThat(MediaTypes.detect(zip("[Content_Types].xml", "word/document.xml"))).isEmpty();
		assertThat(MediaTypes.detect(zip("xl/workbook.xml"))).isEmpty();
		assertThat(MediaTypes.detect(bytes("PK\u0003\u0004 zip"))).isEmpty();
		assertThat(MediaTypes.detect(bytes("<html>"))).isEmpty();
		assertThat(MediaTypes.detect(bytes("RIFF1234WAVE"))).isEmpty();
		assertThat(MediaTypes.detect(new byte[0])).isEmpty();
	}

	@Test
	void namesAreOnlyForShowing() {
		assertThat(FileService.cleanName("C:\\Users\\ana\\hoja de vida.pdf")).isEqualTo("hoja de vida.pdf");
		assertThat(FileService.cleanName("../../etc/passwd")).isEqualTo("passwd");
		assertThat(FileService.cleanName("  \u0000 ")).isEqualTo("archivo");
		assertThat(FileService.cleanName(null)).isEqualTo("archivo");
		assertThat(FileService.cleanName("a".repeat(300))).hasSize(255);
		assertThat(S3ObjectStore.asciiName("Cotización \"final\".pdf")).isEqualTo("Cotizacion _final_.pdf");
		assertThat(MediaTypes.extension(MediaTypes.XLSX)).isEqualTo(".xlsx");
	}

}
