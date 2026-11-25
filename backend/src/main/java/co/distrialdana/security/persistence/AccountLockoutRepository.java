package co.distrialdana.security.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountLockoutRepository extends JpaRepository<AccountLockout, UUID> {

}
