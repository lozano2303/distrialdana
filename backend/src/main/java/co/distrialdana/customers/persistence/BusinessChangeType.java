package co.distrialdana.customers.persistence;

/** Qué pide cambiar el cliente de su negocio aprobado (HU-CUS-005). */
public enum BusinessChangeType {

	/** Razón social y nombre del negocio. */
	main_info,
	/** Los datos de una sucursal que ya está aprobada. */
	branch_update,
	/** Una sucursal más. */
	new_branch

}
