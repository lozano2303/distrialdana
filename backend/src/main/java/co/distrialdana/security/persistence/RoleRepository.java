package co.distrialdana.security.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface RoleRepository extends JpaRepository<Role, Long> {

	Optional<Role> findByCode(String code);

	List<Role> findByCodeIn(Collection<String> codes);

	List<Role> findAllByOrderByIdAsc();

	/**
	 * Bloquea la fila del rol hasta que termine la transacción. Así dos administradores no le quitan el rol, a la vez,
	 * a los dos últimos que lo tienen.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Role r where r.code = :code")
	Optional<Role> lockByCode(@Param("code") String code);

}
