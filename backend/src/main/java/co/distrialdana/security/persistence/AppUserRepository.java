package co.distrialdana.security.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	/**
	 * Busca por correo sin distinguir mayúsculas. Hibernate manda el parámetro como varchar y
	 * PostgreSQL compararía como texto normal: por eso se convierte a citext, y así usa el índice único.
	 */
	@Query(value = "select * from security.app_user where email = cast(:email as citext)", nativeQuery = true)
	Optional<AppUser> findByEmail(@Param("email") String email);

}
