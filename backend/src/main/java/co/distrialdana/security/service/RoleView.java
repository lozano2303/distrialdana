package co.distrialdana.security.service;

/** Un rol del catálogo, con el tipo de usuario al que se puede asignar ({@code internal} o {@code customer}). */
public record RoleView(String code, String name, String description, String userType) {
}
