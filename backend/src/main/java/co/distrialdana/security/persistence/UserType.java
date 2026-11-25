package co.distrialdana.security.persistence;

import jakarta.persistence.EnumeratedValue;

/** Tipo de usuario. En la base: {@code security.user_type_enum}. */
public enum UserType {

	INTERNAL("internal"),
	CUSTOMER("customer");

	@EnumeratedValue
	private final String code;

	UserType(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

}
