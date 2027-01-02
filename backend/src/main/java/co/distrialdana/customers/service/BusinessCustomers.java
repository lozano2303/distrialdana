package co.distrialdana.customers.service;

/**
 * Los clientes del ERP de un mismo negocio, para las consultas que miran todo el negocio y no una sucursal (HU-CUS-003):
 * los de todas las sucursales de su registro aprobado, también las deshabilitadas. Sin registro aprobado, solo ese
 * cliente. Lo que recibe es una columna o un parámetro de la consulta, nunca un dato del usuario.
 */
public final class BusinessCustomers {

	private BusinessCustomers() {
	}

	/** Una subconsulta con los {@code customer_id} del negocio de ese cliente, él incluido. */
	public static String of(String customerId) {
		return """
				(select {customerId} union
				 select bc_other.customer_id from customers.business_registration_branch bc_own
				 join customers.business_registration bc_r using (business_registration_id)
				 join customers.business_registration_branch bc_other using (business_registration_id)
				 where bc_own.customer_id = {customerId} and bc_r.status = 'approved' and bc_other.customer_id is not null)"""
			.replace("{customerId}", customerId);
	}

	/** Si el negocio de ese cliente tiene las reservas suspendidas, sin importar en qué sucursal llegó al límite. */
	public static String suspended(String customerId) {
		return """
				exists (select 1 from customers.customer_reservation_suspension bc_s
				        where bc_s.lifted_at is null and bc_s.customer_id in\s""" + of(customerId) + ")";
	}

}
