package co.distrialdana.security.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {

	/** Si otra cuenta ya tiene ese documento. */
	boolean existsByDocumentTypeAndDocumentNumberAndIdNot(String documentType, String documentNumber, UUID id);

}
