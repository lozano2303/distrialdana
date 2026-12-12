package co.distrialdana.customers.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cuerpo de PUT /me/business-registration/contact (BusinessContactInput). */
record BusinessContactRequest(
		@NotBlank @Size(max = 30) @Pattern(regexp = "\\s*" + BusinessRegistrationRequest.PHONE + "\\s*") String phone,
		@NotBlank @Email @Size(max = 254) String email) {
}
