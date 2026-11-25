package co.distrialdana.security.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VerificationCodeRepository extends JpaRepository<VerificationCode, Long> {

	/** El último código de un propósito que no se ha usado. Puede estar vencido: quien llama lo revisa. */
	Optional<VerificationCode> findFirstByAppUserAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(AppUser appUser,
			VerificationPurpose purpose);

	List<VerificationCode> findByAppUserAndPurposeAndUsedAtIsNull(AppUser appUser, VerificationPurpose purpose);

}
