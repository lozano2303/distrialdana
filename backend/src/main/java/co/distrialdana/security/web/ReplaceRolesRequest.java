package co.distrialdana.security.web;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/** Los roles con los que debe quedar el usuario. Reemplazan los que tenía. */
record ReplaceRolesRequest(@NotEmpty @Size(max = 10) List<@NotBlank @Size(max = 30) String> roles) {
}
