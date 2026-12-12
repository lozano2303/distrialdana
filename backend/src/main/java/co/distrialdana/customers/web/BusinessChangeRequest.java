package co.distrialdana.customers.web;

import co.distrialdana.customers.persistence.BusinessChangeType;
import co.distrialdana.customers.service.BusinessChangeService.ChangeInput;
import co.distrialdana.customers.service.ChangeViews.MainInfoView;
import co.distrialdana.customers.service.ReviewViews.BranchView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /me/business-registration/changes (BusinessChangeInput): cada tipo trae lo suyo. */
record BusinessChangeRequest(@NotNull BusinessChangeType changeType, @Valid MainInfo mainInfo, Long branchId,
		@Valid BusinessRegistrationRequest.BranchRequest branch) {

	record MainInfo(@NotBlank @Size(max = 150) String legalName, @NotBlank @Size(max = 150) String businessName) {
	}

	@AssertTrue
	boolean isComplete() {
		return changeType == null || switch (changeType) {
			case main_info -> mainInfo != null;
			case branch_update -> branchId != null && branch != null;
			case new_branch -> branch != null;
		};
	}

	/** Sin espacios de más, y solo lo de su tipo. */
	ChangeInput toInput() {
		return switch (changeType) {
			case main_info -> new ChangeInput(changeType,
					new MainInfoView(mainInfo.legalName().strip(), mainInfo.businessName().strip()), null, null);
			case branch_update -> new ChangeInput(changeType, null, branchId, branchView());
			case new_branch -> new ChangeInput(changeType, null, null, branchView());
		};
	}

	private BranchView branchView() {
		String neighborhood = branch.neighborhood();
		return new BranchView(branch.address().strip(),
				neighborhood == null || neighborhood.isBlank() ? null : neighborhood.strip(), branch.municipalityId(),
				branch.latitude(), branch.longitude());
	}

}
