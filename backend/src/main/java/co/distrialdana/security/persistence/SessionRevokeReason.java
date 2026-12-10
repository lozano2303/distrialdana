package co.distrialdana.security.persistence;

import jakarta.persistence.EnumeratedValue;

/** Por qué se cerró una sesión. refresh_token_reuse es señal de robo. En la base: {@code security.session_revoke_reason_enum}. */
public enum SessionRevokeReason {

	LOGOUT("logout"),
	PASSWORD_CHANGE("password_change"),
	REFRESH_TOKEN_REUSE("refresh_token_reuse"),
	ADMIN_ACTION("admin_action"),
	ACCOUNT_DEACTIVATED("account_deactivated"),
	/** Intentos fallidos al confirmar la contraseña con la sesión abierta bloquearon la cuenta. */
	REAUTH_FAILED("reauth_failed");

	@EnumeratedValue
	private final String code;

	SessionRevokeReason(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

}
