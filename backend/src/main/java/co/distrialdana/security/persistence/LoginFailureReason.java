package co.distrialdana.security.persistence;

import jakarta.persistence.EnumeratedValue;

/** Por qué falló un inicio de sesión. En la base: {@code security.login_failure_reason_enum}. */
public enum LoginFailureReason {

	BAD_PASSWORD("bad_password"),
	UNKNOWN_EMAIL("unknown_email"),
	ACCOUNT_LOCKED("account_locked"),
	ACCOUNT_INACTIVE("account_inactive"),
	EMAIL_NOT_VERIFIED("email_not_verified"),
	IP_LIMIT_REACHED("ip_limit_reached");

	@EnumeratedValue
	private final String code;

	LoginFailureReason(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

}
