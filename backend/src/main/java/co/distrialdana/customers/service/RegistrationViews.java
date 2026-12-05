package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;

/** Lo que ve el cliente de su registro (contracts/06-customers.yaml, MyBusinessRegistration). Nada del ERP. */
public final class RegistrationViews {

	private RegistrationViews() {
	}

	public record MyBranchView(long branchId, String address, String neighborhood, int municipalityId,
			BigDecimal latitude, BigDecimal longitude, UUID customerId, Integer agencyId, boolean canReserve) {
	}

	public record MyRegistrationView(UUID registrationId, String status, String businessName,
			boolean quickReviewRequested, String reviewNote, List<MyBranchView> branches, Instant createdAt) {

		public MyRegistrationView {
			branches = List.copyOf(branches);
		}

	}

	/**
	 * Mientras no esté aprobado, ninguna sucursal puede reservar. Al aprobarse (corte 2) cada sucursal trae su cliente,
	 * su agencia y si ese cliente puede reservar.
	 */
	static MyRegistrationView mine(BusinessRegistration registration) {
		return new MyRegistrationView(registration.getId(), registration.getStatus().name(),
				registration.getBusinessName(), registration.getQuickReviewRequestedAt() != null,
				registration.getReviewNote(), registration.getBranches().stream().map(RegistrationViews::mine).toList(),
				registration.getCreatedAt());
	}

	private static MyBranchView mine(BusinessRegistrationBranch branch) {
		return new MyBranchView(branch.getId(), branch.getAddress(), branch.getNeighborhood(),
				branch.getMunicipalityId(), branch.getLatitude(), branch.getLongitude(), branch.getCustomerId(), null,
				false);
	}

}
