package co.distrialdana.customers.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El motivo que le llega al cliente. */
record RejectRequest(@NotBlank @Size(max = 250) String note) {
}
