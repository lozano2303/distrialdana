package co.distrialdana.merchandising.api;

import java.net.InetAddress;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.merchandising.application.Settings;
import co.distrialdana.merchandising.application.Settings.TaggedSettings;
import co.distrialdana.merchandising.domain.MerchandisingSettings;
import co.distrialdana.merchandising.domain.SettingsRuleBroken;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** La configuración de mercadeo (contracts/08-merchandising.yaml). La ve el coordinador; la cambia el administrador. */
@RestController
@RequestMapping("/api/v1/merchandising/settings")
class SettingsController {

	private final Settings settings;

	SettingsController(Settings settings) {
		this.settings = settings;
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('marketing_coordinator', 'admin')")
	ResponseEntity<SettingsBody> get() {
		return answer(settings.get());
	}

	@PutMapping
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<SettingsBody> change(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody SettingsBody request, HttpServletRequest http) {
		return answer(settings.change(toSettings(request), ifMatch, CurrentUser.id(jwt),
				InetAddress.ofLiteral(http.getRemoteAddr())));
	}

	private static ResponseEntity<SettingsBody> answer(TaggedSettings tagged) {
		return ResponseEntity.ok().eTag(tagged.tag()).body(SettingsBody.of(tagged.settings()));
	}

	private static MerchandisingSettings toSettings(SettingsBody request) {
		try {
			return request.toSettings();
		}
		catch (SettingsRuleBroken ex) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_settings",
					"La configuración no es válida", switch (ex.rule()) {
						case NOT_A_MONDAY -> "El día de referencia debe ser un lunes.";
						case WEEK_INCOMPLETE -> "La jornada lleva cada día de lunes a sábado una sola vez.";
						case STARTS_TOO_LATE -> "La entrada debe ser antes del mediodía.";
						case ENDS_BEFORE_START -> "La salida debe ser después de la entrada.";
						case TARGET_DOES_NOT_FIT -> "La meta de visitas no cabe en la jornada.";
					});
		}
	}

}
