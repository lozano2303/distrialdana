package co.distrialdana.security.service;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRoleRepository;

/** GET /me. Los documentos pendientes por aceptar llegan cuando se decida si se exigen (por confirmar). */
@Service
public class MeService {

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final LoginCredentialsRepository credentials;

	private final UserRoleRepository userRoles;

	MeService(AppUserRepository users, UserProfileRepository profiles, LoginCredentialsRepository credentials,
			UserRoleRepository userRoles) {
		this.users = users;
		this.profiles = profiles;
		this.credentials = credentials;
		this.userRoles = userRoles;
	}

	@Transactional(readOnly = true)
	public MeView me(UUID userId) {
		AppUser user = users.findById(userId)
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"La sesión ya no es válida."));
		UserProfile profile = profiles.findById(userId).orElse(null);
		return new MeView(user.getId(), user.getEmail(), user.getEmailVerifiedAt() != null, user.getUserType().code(),
				profile == null ? null : profile.getFirstName(), profile == null ? null : profile.getLastName(),
				profile == null ? null : profile.getPhone(), userRoles.findRoleCodes(userId),
				credentials.existsById(userId));
	}

}
