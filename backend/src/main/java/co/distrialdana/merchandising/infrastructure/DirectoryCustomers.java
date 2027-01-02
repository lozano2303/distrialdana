package co.distrialdana.merchandising.infrastructure;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import co.distrialdana.customers.CustomerDirectory;
import co.distrialdana.customers.CustomerDirectory.Entry;
import co.distrialdana.customers.CustomerDirectory.EntryPage;
import co.distrialdana.merchandising.application.RouteCustomers;

/** Los clientes de las rutas, desde customers. */
@Component
class DirectoryCustomers implements RouteCustomers {

	private final CustomerDirectory directory;

	DirectoryCustomers(CustomerDirectory directory) {
		this.directory = directory;
	}

	@Override
	public Map<UUID, RouteCustomer> find(Collection<UUID> customerIds) {
		return directory.find(customerIds)
			.stream()
			.map(DirectoryCustomers::of)
			.collect(Collectors.toMap(RouteCustomer::customerId, customer -> customer));
	}

	@Override
	public CustomerPage search(String query, Integer municipalityId, int page, int size) {
		EntryPage found = directory.searchActive(query, municipalityId, page, size);
		return new CustomerPage(found.items().stream().map(DirectoryCustomers::of).toList(), found.total());
	}

	private static RouteCustomer of(Entry entry) {
		Status status = switch (entry.status()) {
			case ACTIVE -> Status.ACTIVE;
			case INACTIVE -> Status.INACTIVE;
			case DISABLED -> Status.DISABLED;
		};
		return new RouteCustomer(entry.customerId(), entry.businessName(), entry.address(), entry.municipalityName(),
				entry.zone(), entry.salesChannel(), status);
	}

}
