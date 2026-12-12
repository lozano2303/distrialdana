package co.distrialdana.customers.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Por qué se deshabilita o se habilita una sucursal (el cliente lo lee) y si el cambio va también al ERP. */
record BranchStatusRequest(@NotBlank @Size(max = 250) String reason, @NotNull Boolean syncErp) {
}
