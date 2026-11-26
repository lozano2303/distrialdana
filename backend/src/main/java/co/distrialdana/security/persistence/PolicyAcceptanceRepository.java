package co.distrialdana.security.persistence;

import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PolicyAcceptanceRepository extends JpaRepository<PolicyAcceptance, Long> {

	/** Los ids de los documentos que la persona ya aceptó, de cualquier versión. */
	@Query("select pa.legalDocument.id from PolicyAcceptance pa where pa.appUser.id = :userId")
	Set<Long> findAcceptedDocumentIds(@Param("userId") UUID userId);

}
