package co.distrialdana.customers.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BusinessRegistrationRepository extends JpaRepository<BusinessRegistration, UUID> {

	/** El registro más reciente de la cuenta, en cualquier estado. */
	Optional<BusinessRegistration> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

	/** Pendiente, en cartera o aprobado: el mismo filtro del índice único parcial uq_business_registration_app_user_open. */
	@Query(nativeQuery = true, value = """
			select exists (select 1 from customers.business_registration
			               where app_user_id = :userId and status in ('pending', 'new_customer', 'approved'))""")
	boolean hasOpen(UUID userId);

	/**
	 * Marca la verificación rápida solo la primera vez y solo si el registro sigue esperando revisión. Devuelve 1 si la
	 * marcó: así, dos peticiones a la vez publican un solo aviso.
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(nativeQuery = true, value = """
			update customers.business_registration set quick_review_requested_at = :at, updated_at = now()
			where business_registration_id = :id and quick_review_requested_at is null
			  and status in ('pending', 'new_customer')""")
	int markQuickReview(UUID id, Instant at);

}
