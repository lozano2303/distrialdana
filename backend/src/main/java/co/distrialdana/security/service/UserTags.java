package co.distrialdana.security.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.TreeSet;

/**
 * La versión de un usuario para el administrador (ETag de GET /users/{userId} e If-Match de sus cambios). Sale de lo
 * que el administrador puede cambiar, el estado y los roles: así un inicio de sesión del usuario no le cambia la
 * versión a quien lo está editando.
 */
final class UserTags {

	private UserTags() {
	}

	static String of(String status, Collection<String> roles) {
		String joined = status + "|" + String.join(",", new TreeSet<>(roles));
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8));
			return "\"" + HexFormat.of().formatHex(digest, 0, 8) + "\"";
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("La JVM no trae SHA-256", ex);
		}
	}

}
