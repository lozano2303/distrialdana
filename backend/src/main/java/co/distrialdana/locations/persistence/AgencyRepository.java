package co.distrialdana.locations.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface AgencyRepository extends JpaRepository<Agency, Short> {

	boolean existsByNameIgnoreCaseAndIdNot(String name, Short id);

	boolean existsByNameIgnoreCase(String name);

	Optional<Agency> findByHeadquartersTrue();

	/** Bloquea la agencia mientras se cambia: dos cambios a la vez sobre la misma esperan su turno. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Agency a where a.id = :id")
	Optional<Agency> lockById(Short id);

}
