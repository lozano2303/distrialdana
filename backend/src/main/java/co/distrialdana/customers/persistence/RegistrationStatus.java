package co.distrialdana.customers.persistence;

/** Estado del registro del negocio. En la base: {@code customers.registration_status_enum}. */
public enum RegistrationStatus {

	/** Enviado; lo revisa un asesor o un administrador. */
	pending,
	/** No está en el ERP: cartera lo crea allá y lo aprueba. */
	new_customer,
	/** Cada sucursal quedó unida a un cliente del ERP: puede reservar y cotizar. */
	approved,
	/** No corresponde a un negocio o el documento ya tiene cuenta. */
	rejected,
	/** Estaba aprobado y se retiró. */
	revoked;

	/** Mientras está abierto, la cuenta no puede enviar otro registro. */
	public boolean isOpen() {
		return this == pending || this == new_customer || this == approved;
	}

	/** Todavía espera una revisión. */
	public boolean isAwaitingReview() {
		return this == pending || this == new_customer;
	}

}
