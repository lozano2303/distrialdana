package co.distrialdana.security.persistence;

import jakarta.persistence.EnumeratedValue;

/** Proveedor de inicio de sesión externo. En la base: {@code security.oauth_provider_enum}. */
public enum OAuthProvider {

	GOOGLE("google");

	@EnumeratedValue
	private final String code;

	OAuthProvider(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

}
