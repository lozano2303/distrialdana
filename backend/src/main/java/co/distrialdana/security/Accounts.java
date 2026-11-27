package co.distrialdana.security;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;

/** Lo que los demás módulos pueden saber de una cuenta, sin leer las tablas de security. */
@Service
public class Accounts {

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	Accounts(AppUserRepository users, UserProfileRepository profiles) {
		this.users = users;
		this.profiles = profiles;
	}

	/** A dónde escribirle a una persona. {@code firstName} es vacío si todavía no tiene perfil. */
	public record Contact(String email, String firstName) {
	}

	/** El correo y el nombre de una cuenta; vacío si no existe o ya está inactiva. */
	@Transactional(readOnly = true)
	public Optional<Contact> contactOf(UUID userId) {
		return users.findById(userId)
			.filter(user -> !"inactive".equals(user.getStatus().getCode()))
			.map(user -> new Contact(user.getEmail(),
					profiles.findById(userId).map(UserProfile::getFirstName).orElse("")));
	}

}
