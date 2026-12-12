package co.distrialdana.customers.web;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /me/business-registration (BusinessRegistrationInput). */
record BusinessRegistrationRequest(@NotBlank @Size(max = 30) String documentType,
		@NotBlank @Pattern(regexp = "[0-9A-Za-z][0-9A-Za-z.\\- ]{3,19}") String taxId,
		@NotBlank @Size(max = 150) String legalName, @NotBlank @Size(max = 150) String businessName,
		@NotBlank @Pattern(regexp = BusinessRegistrationRequest.PHONE) String phone, @NotBlank @Email @Size(max = 254) String email,
		@NotEmpty @Size(max = 20) List<@Valid @NotNull BranchRequest> branches) {

	/** Dígitos y espacios, con el indicativo opcional. */
	static final String PHONE = "\\+?[0-9 ]{7,30}";

	record BranchRequest(@NotBlank @Size(max = 200) String address, @Size(max = 60) String neighborhood,
			@NotNull Integer municipalityId, @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
			@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {

		/** La ubicación va completa o no va. */
		@AssertTrue
		boolean isLocationComplete() {
			return (latitude == null) == (longitude == null);
		}

	}

}
