package co.distrialdana.security.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

	/** Los códigos de los roles de un usuario, para el token de acceso. */
	@Query("select ur.role.code from UserRole ur where ur.appUser.id = :userId order by ur.role.code")
	List<String> findRoleCodes(@Param("userId") UUID userId);

	@Query("select ur from UserRole ur join fetch ur.role where ur.appUser.id = :userId")
	List<UserRole> findByUserId(@Param("userId") UUID userId);

	/** Cuántas cuentas activas tienen el rol, sin contar la indicada. */
	@Query("""
			select count(ur) from UserRole ur
			where ur.role.code = :roleCode and ur.appUser.status.code = 'active' and ur.appUser.id <> :userId
			""")
	long countActiveWithRoleExcept(@Param("roleCode") String roleCode, @Param("userId") UUID userId);

	/** Cuántas cuentas activas con el rol ya iniciaron sesión alguna vez. */
	@Query("""
			select count(ur) from UserRole ur
			where ur.role.code = :roleCode and ur.appUser.status.code = 'active' and ur.appUser.lastLoginAt is not null
			""")
	long countActiveUsedWithRole(@Param("roleCode") String roleCode);

}
