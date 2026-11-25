package co.distrialdana.security.persistence;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, Long> {

	/** Intentos desde una IP en la ventana: máximo 20 en 15 minutos (RNF-SEG-05). */
	long countByIpAddressAndCreatedAtAfter(InetAddress ipAddress, Instant since);

	/** El intento más viejo de la ventana: dice cuándo se libera la IP. */
	Optional<LoginAttempt> findFirstByIpAddressAndCreatedAtAfterOrderByCreatedAtAsc(InetAddress ipAddress, Instant since);

}
