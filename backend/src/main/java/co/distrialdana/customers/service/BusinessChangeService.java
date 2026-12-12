package co.distrialdana.customers.service;

import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.BusinessChangeSubmitted;
import co.distrialdana.customers.persistence.BusinessChangeType;
import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;
import co.distrialdana.customers.persistence.BusinessRegistrationRepository;
import co.distrialdana.customers.persistence.RegistrationStatus;
import co.distrialdana.customers.service.BusinessChanges.BusinessChange;
import co.distrialdana.customers.service.ChangeViews.MainInfoView;
import co.distrialdana.customers.service.ChangeViews.MyChangeView;
import co.distrialdana.customers.service.ReviewViews.BranchView;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.RateLimiter;

/**
 * El cliente pide cambiar su negocio aprobado o agregar una sucursal (HU-CUS-005 CA3 y CA4). Queda en revisión: mientras
 * tanto mandan los datos anteriores y sigue comprando. Nada de lo que responde sale del ERP.
 */
@Service
public class BusinessChangeService {

	private final BusinessRegistrationRepository registrations;

	private final BusinessChanges changes;

	private final Municipalities municipalities;

	private final RateLimiter limiter;

	private final ApplicationEventPublisher events;

	BusinessChangeService(BusinessRegistrationRepository registrations, BusinessChanges changes,
			Municipalities municipalities, RateLimiter limiter, ApplicationEventPublisher events) {
		this.registrations = registrations;
		this.changes = changes;
		this.municipalities = municipalities;
		this.limiter = limiter;
		this.events = events;
	}

	/** Lo que pide, con la forma ya validada por la capa web: {@code mainInfo} o {@code branch}, según el tipo. */
	public record ChangeInput(BusinessChangeType type, MainInfoView mainInfo, Long branchId, BranchView branch) {
	}

	@Transactional
	public MyChangeView request(UUID userId, ChangeInput input) {
		limiter.check(BusinessContactService.PER_USER, userId.toString());
		UUID registrationId = changes.lockLatestRegistration(userId)
			.orElseThrow(BusinessRegistrationService::notRegistered);
		BusinessRegistration registration = registrations.findById(registrationId).orElseThrow();
		if (registration.getStatus() != RegistrationStatus.approved) {
			throw new ApiException(HttpStatus.CONFLICT, "registration_not_approved", "Tu negocio no está aprobado",
					"Podrás pedir cambios cuando aprobemos tu negocio.");
		}
		BusinessChange change = switch (input.type()) {
			case main_info -> mainInfo(registration, input.mainInfo());
			case branch_update -> branchUpdate(registration, input.branchId(), input.branch());
			case new_branch -> newBranch(registration, input.branch());
		};
		events.publishEvent(BusinessChangeSubmitted.of(change.id(), registrationId, userId,
				registration.getBusinessName(), ChangeViews.municipalityIds(change, registration)));
		return ChangeViews.mine(change);
	}

	private BusinessChange mainInfo(BusinessRegistration registration, MainInfoView requested) {
		requireNoneOpen(registration.getId(), BusinessChangeType.main_info, null);
		if (ChangeViews.changedFields(registration, requested.legalName(), requested.businessName()).isEmpty()) {
			throw nothingToChange();
		}
		return changes.add(registration.getId(), BusinessChangeType.main_info, null, requested.legalName(),
				requested.businessName(), null);
	}

	private BusinessChange branchUpdate(BusinessRegistration registration, long branchId, BranchView requested) {
		BusinessRegistrationBranch branch = registration.getBranches()
			.stream()
			.filter(candidate -> candidate.getId() == branchId)
			.findFirst()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "branch_not_found", "Esa sucursal no existe",
					"Tu negocio no tiene esa sucursal."));
		if (branch.getDisabledReason() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "branch_disabled", "Esa sucursal está deshabilitada",
					"Escríbele a tu asesor para habilitarla otra vez.");
		}
		requireNoneOpen(registration.getId(), BusinessChangeType.branch_update, branchId);
		requireMunicipality(requested);
		if (ChangeViews.changedFields(ChangeViews.branch(branch), requested).isEmpty()) {
			throw nothingToChange();
		}
		return changes.add(registration.getId(), BusinessChangeType.branch_update, branchId, null, null, requested);
	}

	private BusinessChange newBranch(BusinessRegistration registration, BranchView requested) {
		requireMunicipality(requested);
		return changes.add(registration.getId(), BusinessChangeType.new_branch, null, null, null, requested);
	}

	@Transactional
	public void cancel(UUID userId, UUID changeId) {
		UUID registrationId = changes.find(changeId).orElseThrow(BusinessChangeService::notFound).registrationId();
		if (!registrations.findById(registrationId).orElseThrow().getUserId().equals(userId)) {
			throw notFound();
		}
		changes.lockRegistration(registrationId);
		// Otra vez, ya con el registro bloqueado: un revisor pudo haberlo cerrado mientras tanto
		if (!changes.find(changeId).orElseThrow(BusinessChangeService::notFound).status().isOpen()) {
			throw notOpen("Ya lo revisamos o lo habías cancelado. Vuelve a cargar la página.");
		}
		changes.cancel(changeId);
	}

	/** El registro está bloqueado: nadie más abre uno entre esta consulta y el insert. */
	private void requireNoneOpen(UUID registrationId, BusinessChangeType type, Long branchId) {
		boolean open = changes.visibleToOwner(registrationId)
			.stream()
			.anyMatch(change -> change.status().isOpen() && change.type() == type
					&& (branchId == null || branchId.equals(change.branchId())));
		if (open) {
			throw new ApiException(HttpStatus.CONFLICT, "change_already_open", "Ya tienes un cambio en revisión",
					"Espera a que lo revisemos o cancélalo para pedir otro.");
		}
	}

	private void requireMunicipality(BranchView branch) {
		if (!municipalities.unknown(Set.of(branch.municipalityId())).isEmpty()) {
			throw CustomerLinker.unprocessable("unknown_municipality", "Ese municipio no existe",
					"No existe el municipio " + branch.municipalityId() + ".");
		}
	}

	private static ApiException nothingToChange() {
		return CustomerLinker.unprocessable("nothing_to_change", "No cambiaste nada",
				"Los datos son los mismos que ya tienes.");
	}

	static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "change_not_found", "Ese cambio no existe",
				"No hay un cambio con ese identificador.");
	}

	static ApiException notOpen(String detail) {
		return new ApiException(HttpStatus.CONFLICT, "change_not_open", "Ese cambio ya no está en revisión", detail);
	}

}
