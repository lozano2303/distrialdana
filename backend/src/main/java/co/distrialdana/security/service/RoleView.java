package co.distrialdana.security.service;

import java.util.List;

/**
 * Un rol del catálogo, con el tipo de usuario al que se puede asignar ({@code internal} o {@code customer}) y los
 * códigos de sus permisos.
 */
public record RoleView(String code, String name, String description, String userType, List<String> permissions) {

	public RoleView {
		permissions = List.copyOf(permissions);
	}

}
