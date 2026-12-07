package co.distrialdana.erp.application;

import java.time.Instant;
import java.util.List;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.erp.domain.CustomerRecord;
import co.distrialdana.erp.domain.Issue;

/** customers: recibe los clientes del maestro ya traducidos. Devuelve los avisos de lo que cargó. */
@SecondaryPort
public interface CustomerTarget {

	List<Issue> load(List<CustomerRecord> customers, Instant syncedAt);

}
