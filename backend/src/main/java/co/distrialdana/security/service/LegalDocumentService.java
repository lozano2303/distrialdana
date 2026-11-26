package co.distrialdana.security.service;

import java.time.Clock;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.PolicyAccepted;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LegalDocument;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.PolicyAcceptance;
import co.distrialdana.security.persistence.PolicyAcceptanceRepository;

/**
 * Documentos legales: la versión vigente de cada tipo y la aceptación de quien ya tiene cuenta (RNF-PRI-01,
 * RNF-PRI-02). Una versión nueva aparece en pendingPolicies de GET /me; exigirla para seguir es por confirmar.
 */
@Service
public class LegalDocumentService {

	private final LegalDocumentRepository documents;

	private final PolicyAcceptanceRepository acceptances;

	private final AppUserRepository users;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	LegalDocumentService(LegalDocumentRepository documents, PolicyAcceptanceRepository acceptances,
			AppUserRepository users, ApplicationEventPublisher events, Clock clock) {
		this.documents = documents;
		this.acceptances = acceptances;
		this.users = users;
		this.events = events;
		this.clock = clock;
	}

	/** La versión vigente de cada tipo, en un orden fijo. */
	@Transactional(readOnly = true)
	public List<LegalDocumentView> current() {
		return documents.findCurrent(clock.instant())
			.stream()
			.sorted(Comparator.comparing(LegalDocument::getDocumentType))
			.map(LegalDocumentView::of)
			.toList();
	}

	/** Las versiones vigentes que la persona todavía no ha aceptado. */
	@Transactional(readOnly = true)
	public List<LegalDocumentView> pending(UUID userId) {
		Set<Long> accepted = acceptances.findAcceptedDocumentIds(userId);
		return current().stream().filter(document -> !accepted.contains(document.legalDocumentId())).toList();
	}

	/**
	 * Guarda la aceptación con la IP y el navegador. Solo sirven versiones vigentes (422 policy_not_current). Lo ya
	 * aceptado no se repite.
	 */
	@Transactional
	public void accept(UUID userId, Collection<Long> legalDocumentIds, RequestOrigin origin) {
		Map<Long, LegalDocument> current = documents.findCurrent(clock.instant())
			.stream()
			.collect(Collectors.toMap(LegalDocument::getId, Function.identity()));
		Set<Long> notCurrent = new TreeSet<>(legalDocumentIds);
		notCurrent.removeAll(current.keySet());
		if (!notCurrent.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "policy_not_current",
					"Ese documento no es el vigente",
					"Vuelve a cargar los documentos: hay una versión más reciente para aceptar.");
		}
		AppUser user = users.getReferenceById(userId);
		Set<Long> already = acceptances.findAcceptedDocumentIds(userId);
		List<Long> accepted = new TreeSet<>(legalDocumentIds).stream().filter(id -> !already.contains(id)).toList();
		for (Long id : accepted) {
			acceptances.save(new PolicyAcceptance(user, current.get(id), origin.ipAddress(), origin.userAgent()));
		}
		if (!accepted.isEmpty()) {
			events.publishEvent(new PolicyAccepted(userId, accepted));
		}
	}

}
