package co.distrialdana.customers.persistence;

/** En qué va un cambio del negocio (HU-CUS-005). {@code new_customer}: una sucursal nueva que espera a cartera. */
public enum BusinessChangeStatus {

	pending, new_customer, approved, rejected, cancelled;

	public boolean isOpen() {
		return this == pending || this == new_customer;
	}

}
