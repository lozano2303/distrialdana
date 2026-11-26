package co.distrialdana.security.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PasswordHistoryRepository extends JpaRepository<PasswordHistory, Long> {

	/** Las anteriores, de la más nueva a la más vieja. */
	List<PasswordHistory> findByAppUserOrderByCreatedAtDescIdDesc(AppUser appUser);

}
