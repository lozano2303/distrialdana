package co.distrialdana.customers.web;

import java.util.UUID;

import jakarta.validation.constraints.Size;

/** Aprobar un cambio: si va al ERP, o el cliente o el código de una sucursal nueva (BusinessChangeApproval). */
record ApproveChangeRequest(Boolean syncErp, UUID customerId, @Size(max = 30) String erpCode) {
}
