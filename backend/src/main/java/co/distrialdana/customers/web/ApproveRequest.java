package co.distrialdana.customers.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** El botón "Aprobar": cada sucursal con su cliente del ERP o con el código que le dio cartera. */
record ApproveRequest(@NotEmpty @Size(max = 50) List<@Valid @NotNull BranchLink> branches) {

	record BranchLink(@NotNull Long branchId, UUID customerId, @Size(max = 30) String erpCode) {
	}

}
