package co.distrialdana.customers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;

import co.distrialdana.customers.service.ErpCustomerLoader;

/**
 * Lo que erp_integration entrega del maestro de clientes del ERP, ya traducido (HU-ERP-001). Solo este módulo escribe
 * sus tablas: la importación llama aquí dentro de su transacción, así que si falla no cambia nada.
 */
@Service
public class ErpCustomers {

	private final ErpCustomerLoader loader;

	ErpCustomers(ErpCustomerLoader loader) {
		this.loader = loader;
	}

	/** Un cliente del ERP con su fila del reporte, para que los avisos digan de dónde salen. */
	public record ErpCustomer(int rowNumber, String erpCode, String businessName, String taxId, int agencyId,
			Integer municipalityId, String address, String zone, BigDecimal latitude, BigDecimal longitude,
			String channel, boolean active) {
	}

	/** Algo que se cargó pero no cuadra. Sin fila, es de todo el reporte. Nunca lleva datos del cliente. */
	public record Notice(Integer rowNumber, String field, String detail) {
	}

	public record LoadResult(int loaded, List<Notice> warnings) {

		public LoadResult {
			warnings = List.copyOf(warnings);
		}

	}

	/**
	 * Crea o actualiza cada cliente por su código. A los que tienen un registro aprobado no les pisa la dirección, el
	 * barrio ni la ubicación: ahí manda la plataforma, y si el ERP trae otra, la deja en la lista de cambios. Los que no
	 * vienen no se desactivan.
	 */
	public LoadResult load(List<ErpCustomer> customers, Instant syncedAt) {
		return loader.load(customers, syncedAt);
	}

}
