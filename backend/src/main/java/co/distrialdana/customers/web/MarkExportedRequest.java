package co.distrialdana.customers.web;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Los cambios que cartera ya cargó en el ERP. */
record MarkExportedRequest(@NotEmpty @Size(max = 1000) List<@NotNull Long> changeIds) {
}
