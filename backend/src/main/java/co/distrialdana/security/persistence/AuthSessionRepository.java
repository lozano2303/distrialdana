package co.distrialdana.security.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthSessionRepository extends JpaRepository<AuthSession, Long> {

	Optional<AuthSession> findByJti(UUID jti);

}
