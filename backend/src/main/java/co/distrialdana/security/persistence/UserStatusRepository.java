package co.distrialdana.security.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserStatusRepository extends JpaRepository<UserStatus, Short> {

	Optional<UserStatus> findByCode(String code);

}
