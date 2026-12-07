package co.distrialdana.erp.infrastructure;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

import co.distrialdana.customers.ErpCustomers;
import co.distrialdana.customers.ErpCustomers.ErpCustomer;
import co.distrialdana.erp.application.CustomerTarget;
import co.distrialdana.erp.domain.CustomerRecord;
import co.distrialdana.erp.domain.Issue;

/** Entrega los clientes a customers por su interfaz pública, dentro de la transacción de la importación. */
@Component
class CustomersTarget implements CustomerTarget {

	private final ErpCustomers customers;

	CustomersTarget(ErpCustomers customers) {
		this.customers = customers;
	}

	@Override
	public List<Issue> load(List<CustomerRecord> records, Instant syncedAt) {
		List<ErpCustomer> customerList = records.stream()
			.map(record -> new ErpCustomer(record.rowNumber(), record.erpCode(), record.businessName(), record.taxId(),
					record.agencyId(), record.municipalityId(), record.address(), record.zone(), record.latitude(),
					record.longitude(), record.channel(), record.active()))
			.toList();
		return customers.load(customerList, syncedAt)
			.warnings()
			.stream()
			.map(notice -> Issue.warning(notice.rowNumber(), notice.field(), notice.detail()))
			.toList();
	}

}
