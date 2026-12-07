package co.distrialdana.erp.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Cómo se comparan los textos del ERP: sin tildes, sin mayúsculas y sin espacios de más. */
public final class Text {

	private static final Pattern MARKS = Pattern.compile("\\p{M}+");

	private static final Pattern SPACES = Pattern.compile("\\s+");

	private Text() {
	}

	/** La llave para comparar: "  Bogotá,  D.C. " → "bogota, d.c.". */
	public static String key(String value) {
		if (value == null) {
			return "";
		}
		String plain = MARKS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD)).replaceAll("");
		return SPACES.matcher(plain.strip()).replaceAll(" ").toLowerCase(Locale.ROOT);
	}

	/** El texto sin espacios a los lados ni dobles; null si queda vacío. */
	public static String clean(String value) {
		if (value == null) {
			return null;
		}
		String clean = SPACES.matcher(value.strip()).replaceAll(" ");
		return clean.isEmpty() ? null : clean;
	}

}
