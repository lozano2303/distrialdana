package co.distrialdana.customers.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Qué revisó el administrador antes de levantar la suspensión. El cliente no lo ve. */
record LiftSuspensionRequest(@NotBlank @Size(max = 250) String note) {
}
