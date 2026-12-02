package co.distrialdana.security.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

	/**
	 * Para renovar: bloquea la fila (SELECT … FOR UPDATE) hasta que termine la transacción. Una segunda renovación con
	 * el mismo token espera y lo ve ya cambiado, así que cuenta como reúso (hallazgo S-03).
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<RefreshToken> findForUpdateByTokenHash(String tokenHash);

	List<RefreshToken> findBySessionAndRevokedAtIsNull(AuthSession session);

}
