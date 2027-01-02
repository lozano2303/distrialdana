package co.distrialdana.merchandising.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Los clientes que se visitan, con su estado de hoy: aquí no se copia nada de ellos. */
@SecondaryPort
public interface RouteCustomers {

	enum Status {

		ACTIVE,
		/** Inactivo en el ERP. */
		INACTIVE,
		/** El administrador le deshabilitó la sucursal. */
		DISABLED

	}

	record RouteCustomer(UUID customerId, String businessName, String address, String municipalityName, String zone,
			String salesChannel, Status status) {

		public boolean canBeVisited() {
			return status == Status.ACTIVE;
		}

	}

	record CustomerPage(List<RouteCustomer> items, long total) {

		public CustomerPage {
			items = List.copyOf(items);
		}

	}

	/** Los que no existen no aparecen. */
	Map<UUID, RouteCustomer> find(Collection<UUID> customerIds);

	/** Solo los que se pueden visitar, por nombre. */
	CustomerPage search(String query, Integer municipalityId, int page, int size);

}
