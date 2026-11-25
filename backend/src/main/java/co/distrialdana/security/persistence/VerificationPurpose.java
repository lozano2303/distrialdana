package co.distrialdana.security.persistence;

import jakarta.persistence.EnumeratedValue;

/** Para qué se envió un código de verificación. En la base: {@code security.verification_purpose_enum}. */
public enum VerificationPurpose {

	ACCOUNT_ACTIVATION("account_activation"),
	PASSWORD_RESET("password_reset"),
	EMAIL_CHANGE("email_change");

	@EnumeratedValue
	private final String code;

	VerificationPurpose(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

}
