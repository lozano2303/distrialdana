package co.distrialdana.security.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LegalDocumentRepository extends JpaRepository<LegalDocument, Long> {

	/** La versión vigente de cada tipo: la de mayor effective_from que ya empezó. */
	@Query("""
			select d from LegalDocument d
			where d.effectiveFrom <= :now
			  and d.effectiveFrom = (select max(o.effectiveFrom) from LegalDocument o
			                         where o.documentType = d.documentType and o.effectiveFrom <= :now)
			""")
	List<LegalDocument> findCurrent(@Param("now") Instant now);

}
