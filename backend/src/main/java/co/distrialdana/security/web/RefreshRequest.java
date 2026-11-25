package co.distrialdana.security.web;

/** Cuerpo de POST /auth/refresh. Solo la app de campo lo manda; la web usa la cookie. */
record RefreshRequest(String refreshToken) {

	@Override
	public String toString() {
		return "RefreshRequest[]";
	}

}
