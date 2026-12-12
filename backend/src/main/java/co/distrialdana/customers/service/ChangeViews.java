package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;
import co.distrialdana.customers.service.BusinessChanges.BusinessChange;
import co.distrialdana.customers.service.ReviewViews.BranchView;
import co.distrialdana.customers.service.ReviewViews.CustomerView;
import co.distrialdana.customers.service.ReviewViews.PageInfo;

/** Los cambios del negocio, para el cliente y para el personal (contracts/06-customers.yaml, HU-CUS-005). */
public final class ChangeViews {

	private ChangeViews() {
	}

	public record MainInfoView(String legalName, String businessName) {
	}

	/** Lo que ve el cliente. Que pasó a cartera no se le dice: para él sigue en revisión. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record MyChangeView(UUID changeId, String changeType, String status, MainInfoView mainInfo, Long branchId,
			BranchView branch, String reviewNote, Instant createdAt) {
	}

	public record ChangeSummaryView(UUID changeId, UUID registrationId, String changeType, String status,
			String businessName, List<Integer> agencyIds, Instant createdAt) {

		public ChangeSummaryView {
			agencyIds = List.copyOf(agencyIds);
		}

	}

	public record ChangePage(List<ChangeSummaryView> items, PageInfo page) {

		public ChangePage {
			items = List.copyOf(items);
		}

	}

	/**
	 * @param changedFields lo que cambia frente a lo de hoy; vacío en una sucursal nueva
	 * @param erpSyncRequired si cambia el municipio: va siempre al ERP, porque de ahí sale la agencia
	 * @param erpCustomers solo en una sucursal nueva: los del mismo documento que no son de ninguna cuenta
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ChangeReviewView(UUID changeId, UUID registrationId, String changeType, String status,
			String businessName, List<Integer> agencyIds, Instant createdAt, int version, MainInfoView currentMainInfo,
			MainInfoView mainInfo, Long branchId, UUID customerId, BranchView currentBranch, BranchView branch,
			List<String> changedFields, boolean erpSyncRequired, boolean agencyChanges, List<CustomerView> erpCustomers,
			UUID suggestedCustomerId) {

		public ChangeReviewView {
			agencyIds = List.copyOf(agencyIds);
			changedFields = List.copyOf(changedFields);
			erpCustomers = erpCustomers == null ? null : List.copyOf(erpCustomers);
		}

	}

	static MyChangeView mine(BusinessChange change) {
		return new MyChangeView(change.id(), change.type().name(),
				change.status().isOpen() ? "in_review" : change.status().name(), mainInfo(change), change.branchId(),
				change.branch(), change.reviewNote(), change.createdAt());
	}

	static MainInfoView mainInfo(BusinessChange change) {
		return change.legalName() == null ? null : new MainInfoView(change.legalName(), change.businessName());
	}

	static BranchView branch(BusinessRegistrationBranch branch) {
		return new BranchView(branch.getAddress(), branch.getNeighborhood(), branch.getMunicipalityId(),
				branch.getLatitude(), branch.getLongitude());
	}

	/** Los campos que cambian, en el orden en que se leen. */
	static List<String> changedFields(BranchView today, BranchView requested) {
		List<String> fields = new ArrayList<>();
		addIf(fields, "address", !today.address().equals(requested.address()));
		addIf(fields, "neighborhood", !Objects.equals(today.neighborhood(), requested.neighborhood()));
		addIf(fields, "municipalityId", today.municipalityId() != requested.municipalityId());
		addIf(fields, "latitude", !same(today.latitude(), requested.latitude()));
		addIf(fields, "longitude", !same(today.longitude(), requested.longitude()));
		return fields;
	}

	static List<String> changedFields(BusinessRegistration registration, String legalName, String businessName) {
		List<String> fields = new ArrayList<>();
		addIf(fields, "legalName", !registration.getLegalName().equals(legalName));
		addIf(fields, "businessName", !registration.getBusinessName().equals(businessName));
		return fields;
	}

	/** De dónde es el cambio: el municipio de la sucursal de hoy o de la nueva; en la información principal, todos. */
	static Set<Integer> municipalityIds(BusinessChange change, BusinessRegistration registration) {
		Set<Integer> ids = new TreeSet<>();
		switch (change.type()) {
			case new_branch -> ids.add(change.branch().municipalityId());
			case branch_update -> ids.add((int) branchOf(registration, change.branchId()).getMunicipalityId());
			case main_info -> registration.getBranches().forEach(branch -> ids.add((int) branch.getMunicipalityId()));
		}
		return ids;
	}

	static BusinessRegistrationBranch branchOf(BusinessRegistration registration, long branchId) {
		return registration.getBranches()
			.stream()
			.filter(branch -> branch.getId() == branchId)
			.findFirst()
			.orElseThrow();
	}

	private static void addIf(List<String> fields, String field, boolean changed) {
		if (changed) {
			fields.add(field);
		}
	}

	private static boolean same(BigDecimal a, BigDecimal b) {
		return a == null || b == null ? a == b : a.compareTo(b) == 0;
	}

}
