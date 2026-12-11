package co.distrialdana.security.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

public interface VerificationCodeRepository extends JpaRepository<VerificationCode, Long> {

	/**
	 * El último código de un propósito que no se ha usado, con la fila bloqueada para escritura (SELECT … FOR UPDATE).
	 * El bloqueo serializa los intentos a la vez sobre el mismo código: así cada intento equivocado suma al contador y
	 * el tope de 5 no se puede saltar con peticiones en paralelo (security-rules.md, hallazgo S-01 de las pruebas de
	 * ruptura). Puede estar vencido: quien llama lo revisa. El tiempo máximo de espera del bloqueo evita que una
	 * petición se quede colgada si otra retiene la fila.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
	Optional<VerificationCode> findFirstByAppUserAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(AppUser appUser,
			VerificationPurpose purpose);

	List<VerificationCode> findByAppUserAndPurposeAndUsedAtIsNull(AppUser appUser, VerificationPurpose purpose);

}
