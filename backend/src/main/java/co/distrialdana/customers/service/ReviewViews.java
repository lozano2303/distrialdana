package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Lo que ve el personal al revisar los registros (contracts/06-customers.yaml). */
public final class ReviewViews {

	private ReviewViews() {
	}

	public record RegistrationSummaryView(UUID registrationId, String status, String businessName,
			List<Integer> agencyIds, boolean quickReviewRequested, boolean hasErpMatch, Instant createdAt) {

		public RegistrationSummaryView {
			agencyIds = List.copyOf(agencyIds);
		}

	}

	public record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	public record RegistrationPage(List<RegistrationSummaryView> items, PageInfo page) {

		public RegistrationPage {
			items = List.copyOf(items);
		}

	}

	public record BranchView(String address, String neighborhood, int municipalityId, BigDecimal latitude,
			BigDecimal longitude) {
	}

	/**
	 * @param suggestedCustomerId el cliente del ERP que la plataforma ya escogió, o null si no hay uno claro
	 * @param changedFields lo que cambió frente a ese cliente: address, phone, email, latitude, longitude
	 */
	public record BranchReviewView(long branchId, BranchView branch, UUID suggestedCustomerId,
			List<String> changedFields) {

		public BranchReviewView {
			changedFields = List.copyOf(changedFields);
		}

	}

	/** Un cliente del ERP (contracts/06-customers.yaml, Customer). */
	public record CustomerView(UUID customerId, String erpCode, String businessName, String taxId, int agencyId,
			Integer municipalityId, String zone, String address, BigDecimal latitude, BigDecimal longitude,
			String salesChannel, boolean active, int deliveryRejections, int falseOrders, boolean reservationsSuspended,
			Instant syncedAt) {
	}

	public record ReviewView(UUID registrationId, String status, int version, String documentType, String taxId,
			String legalName, String businessName, String phone, String email, List<BranchView> branches,
			boolean quickReviewRequested, boolean documentHasApprovedAccount, List<CustomerView> erpCustomers,
			List<BranchReviewView> branchReviews, Instant createdAt) {

		public ReviewView {
			branches = List.copyOf(branches);
			erpCustomers = List.copyOf(erpCustomers);
			branchReviews = List.copyOf(branchReviews);
		}

	}

}
