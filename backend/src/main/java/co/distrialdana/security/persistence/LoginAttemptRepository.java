package co.distrialdana.security.persistence;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, Long> {

	/**
	 * Intentos desde una red en la ventana: máximo 20 en 15 minutos (RNF-SEG-05). La red es la de
	 * {@code ClientNetwork}: la dirección con IPv4 y todo el /64 con IPv6 (S-09). El índice de
	 * {@code (ip_address, created_at)} sirve para {@code <<=}.
	 */
	@Query(value = """
			select count(*) from security.login_attempt
			where ip_address <<= cast(:network as cidr) and created_at > :since
			""", nativeQuery = true)
	long countFromNetworkSince(String network, Instant since);

	/** El intento más viejo de la red en la ventana: dice cuándo se libera. */
	@Query(value = """
			select min(created_at) from security.login_attempt
			where ip_address <<= cast(:network as cidr) and created_at > :since
			""", nativeQuery = true)
	Optional<Instant> oldestFromNetworkSince(String network, Instant since);

}
