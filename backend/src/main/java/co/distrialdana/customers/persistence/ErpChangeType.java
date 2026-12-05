package co.distrialdana.customers.persistence;

/** Qué hay que cargar en el ERP. En la base: {@code customers.erp_change_type_enum}. */
public enum ErpChangeType {

	/** Un cliente que cartera acaba de crear en el ERP, con todos sus datos. */
	new_customer,
	/** Datos que cambiaron frente a lo que tiene el ERP. */
	data_update

}
