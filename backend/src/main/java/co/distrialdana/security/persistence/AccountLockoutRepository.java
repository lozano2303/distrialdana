package co.distrialdana.security.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface AccountLockoutRepository extends JpaRepository<AccountLockout, UUID> {

	/** Crea la fila de la cuenta si no existe. Si dos intentos llegan a la vez, el segundo no choca. */
	@Modifying
	@Query(value = "insert into security.account_lockout (app_user_id) values (:userId) on conflict do nothing",
			nativeQuery = true)
	void createIfMissing(UUID userId);

	/**
	 * La fila bloqueada hasta el fin de la transacción (hallazgo S-04): los intentos de una misma cuenta se revisan
	 * uno detrás de otro, y ninguno se salta el contador.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<AccountLockout> findForUpdateById(UUID userId);

}
