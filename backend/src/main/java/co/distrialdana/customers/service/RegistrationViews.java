package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;
import co.distrialdana.customers.service.ChangeViews.MyChangeView;

/** Lo que ve el cliente de su registro (contracts/06-customers.yaml, MyBusinessRegistration). Nada del ERP. */
public final class RegistrationViews {

	private RegistrationViews() {
	}

	public record MyBranchView(long branchId, String address, String neighborhood, int municipalityId,
			BigDecimal latitude, BigDecimal longitude, UUID customerId, Integer agencyId, boolean canReserve,
			boolean disabled, String disabledReason) {
	}

	/** {@code changes}: los que están en revisión y el último rechazado de cada sección (HU-CUS-005). */
	public record MyRegistrationView(UUID registrationId, String status, String businessName, String documentType,
			String taxId, String legalName, String phone, String email,
			boolean quickReviewRequested, String reviewNote, List<MyBranchView> branches,
			List<MyChangeView> changes, Instant createdAt) {

		public MyRegistrationView {
			branches = List.copyOf(branches);
			changes = List.copyOf(changes);
		}

	}

	/** La agencia del cliente del ERP unido a una sucursal y si puede reservar. */
	record CustomerState(int agencyId, boolean canReserve) {
	}

	/**
	 * Mientras no esté aprobado, ninguna sucursal puede reservar. Aprobado, cada sucursal trae su cliente, su agencia y
	 * si ese cliente puede reservar ({@code states}, solo de los registros aprobados). Una deshabilitada, nunca
	 * (HU-CUS-007).
	 */
	static MyRegistrationView mine(BusinessRegistration registration, Map<UUID, CustomerState> states,
			List<MyChangeView> changes) {
		return new MyRegistrationView(registration.getId(), registration.getStatus().name(),
				registration.getBusinessName(), registration.getDocumentType(), registration.getTaxId(),
				registration.getLegalName(), registration.getPhone(), registration.getEmail(),
				registration.getQuickReviewRequestedAt() != null,
				registration.getReviewNote(),
				registration.getBranches()
					.stream()
					.map(branch -> mine(branch,
							branch.getCustomerId() == null ? null : states.get(branch.getCustomerId())))
					.toList(),
				changes, registration.getCreatedAt());
	}

	private static MyBranchView mine(BusinessRegistrationBranch branch, CustomerState state) {
		return new MyBranchView(branch.getId(), branch.getAddress(), branch.getNeighborhood(),
				branch.getMunicipalityId(), branch.getLatitude(), branch.getLongitude(), branch.getCustomerId(),
				state == null ? null : state.agencyId(), state != null && state.canReserve() && branch.getDisabledReason() == null,
				branch.getDisabledReason() != null, branch.getDisabledReason());
	}

}
