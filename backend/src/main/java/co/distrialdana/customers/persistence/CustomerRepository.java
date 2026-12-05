package co.distrialdana.customers.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

	boolean existsByErpCode(String erpCode);

}
