package co.distrialdana.security.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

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

/**
 * GET /me y PATCH /me/profile.
 * <ul>
 * <li>La versión del perfil (ETag) sale de sus datos editables: no hace falta una columna de versión.</li>
 * <li>Cambiar el perfil exige If-Match con esa versión: sin ella 428, y si alguien lo cambió antes 412.</li>
 * <li>El documento va completo (tipo y número) o vacío, con el formato de su tipo, y no puede ser de otra cuenta.</li>
 * </ul>
 */
@Service
public class MeService {

	private static final Map<String, Pattern> DOCUMENT_FORMATS = Map.of("CC", Pattern.compile("^[0-9]{5,10}$"), "NIT",
			Pattern.compile("^[0-9]{6,10}(-[0-9])?$"), "CE", Pattern.compile("^[A-Z0-9]{4,15}$"), "PP",
			Pattern.compile("^[A-Z0-9]{4,20}$"));

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final LoginCredentialsRepository credentials;

	private final UserRoleRepository userRoles;

	private final LegalDocumentService legalDocuments;

	MeService(AppUserRepository users, UserProfileRepository profiles, LoginCredentialsRepository credentials,
			UserRoleRepository userRoles, LegalDocumentService legalDocuments) {
		this.users = users;
		this.profiles = profiles;
		this.credentials = credentials;
		this.userRoles = userRoles;
		this.legalDocuments = legalDocuments;
	}

	@Transactional(readOnly = true)
	public MeView me(UUID userId) {
		AppUser user = user(userId);
		UserProfile profile = profiles.findById(userId).orElse(null);
		return new MeView(user.getId(), user.getEmail(), user.getEmailVerifiedAt() != null, user.getUserType().code(),
				profile == null ? null : profile.getFirstName(), profile == null ? null : profile.getLastName(),
				profile == null ? null : profile.getDocumentType(),
				profile == null ? null : profile.getDocumentNumber(), profile == null ? null : profile.getPhone(),
				userRoles.findRoleCodes(userId), credentials.existsById(userId), legalDocuments.pending(userId));
	}

	/** La versión del perfil para ETag e If-Match: un hash de los datos que se pueden editar. */
	public static String profileTag(MeView me) {
		String joined = String.join("\u0000", Objects.toString(me.firstName(), ""), Objects.toString(me.lastName(), ""),
				Objects.toString(me.documentType(), ""), Objects.toString(me.documentNumber(), ""),
				Objects.toString(me.phone(), ""));
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8));
			return "\"" + HexFormat.of().formatHex(digest, 0, 8) + "\"";
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("La JVM no trae SHA-256", ex);
		}
	}

	@Transactional
	public MeView updateProfile(UUID userId, String ifMatch, ProfileChanges changes) {
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta la versión",
					"Envía el encabezado If-Match con el ETag que devolvió GET /me.");
		}
		MeView before = me(userId);
		if (!profileTag(before).equals(ifMatch)) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Tus datos cambiaron",
					"Tus datos cambiaron desde otro dispositivo. Vuelve a cargarlos.");
		}
		UserProfile profile = profiles.findById(userId)
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "profile_missing",
					"No hay perfil para editar", "Esta cuenta no tiene datos personales."));

		String firstName = changes.firstName() == null ? profile.getFirstName() : changes.firstName().strip();
		String lastName = changes.lastName() == null ? profile.getLastName() : changes.lastName().strip();
		String phone = changes.phone() == null ? profile.getPhone() : emptyToNull(changes.phone());
		String documentType = profile.getDocumentType();
		String documentNumber = profile.getDocumentNumber();
		if (changes.documentType() != null || changes.documentNumber() != null) {
			documentType = emptyToNull(upper(changes.documentType()));
			documentNumber = emptyToNull(upper(changes.documentNumber()));
			requireValidDocument(userId, documentType, documentNumber);
		}
		profile.update(firstName, lastName, documentType, documentNumber, phone);
		profiles.flush();
		return me(userId);
	}

	private void requireValidDocument(UUID userId, String type, String number) {
		if ((type == null) != (number == null)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "document_incomplete", "Falta parte del documento",
					"Escribe el tipo y el número del documento, o deja los dos vacíos.");
		}
		if (type == null) {
			return;
		}
		Pattern format = DOCUMENT_FORMATS.get(type);
		if (format == null || !format.matcher(number).matches()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_document", "El documento no es válido",
					"Revisa el tipo (CC, CE, NIT o PP) y el número del documento.");
		}
		if (profiles.existsByDocumentTypeAndDocumentNumberAndIdNot(type, number, userId)) {
			throw new ApiException(HttpStatus.CONFLICT, "document_in_use", "Ese documento ya tiene una cuenta",
					"Otra cuenta ya usa ese documento. Si es tuyo, comunícate con la empresa.");
		}
	}

	private static String upper(String value) {
		return value == null ? null : value.strip().toUpperCase(Locale.ROOT);
	}

	private static String emptyToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private AppUser user(UUID userId) {
		return users.findById(userId)
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"La sesión ya no es válida."));
	}

}
