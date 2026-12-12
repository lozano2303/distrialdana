package co.distrialdana.customers.web;

import java.net.InetAddress;
import java.net.URI;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.customers.service.BusinessChangeService;
import co.distrialdana.customers.service.BusinessContactService;
import co.distrialdana.customers.service.BusinessRegistrationService;
import co.distrialdana.customers.service.BusinessRegistrationService.BranchInput;
import co.distrialdana.customers.service.BusinessRegistrationService.RegistrationInput;
import co.distrialdana.customers.service.ChangeViews.MyChangeView;
import co.distrialdana.customers.service.RegistrationViews.MyRegistrationView;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** El registro del negocio, del lado del cliente (contracts/06-customers.yaml, HU-CUS-002 y HU-CUS-005). */
@RestController
@RequestMapping(MyBusinessRegistrationController.MINE)
@PreAuthorize("hasRole('customer')")
class MyBusinessRegistrationController {

	static final String MINE = "/api/v1/customers/me/business-registration";

	private final BusinessRegistrationService registrations;

	private final BusinessContactService contact;

	private final BusinessChangeService changes;

	MyBusinessRegistrationController(BusinessRegistrationService registrations, BusinessContactService contact,
			BusinessChangeService changes) {
		this.registrations = registrations;
		this.contact = contact;
		this.changes = changes;
	}

	@GetMapping
	MyRegistrationView mine(@AuthenticationPrincipal Jwt jwt) {
		return registrations.mine(userId(jwt));
	}

	@PostMapping
	ResponseEntity<MyRegistrationView> submit(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody BusinessRegistrationRequest request) {
		MyRegistrationView created = registrations.submit(userId(jwt),
				new RegistrationInput(request.documentType(), request.taxId(), request.legalName(),
						request.businessName(), request.phone(), request.email(),
						request.branches()
							.stream()
							.map(branch -> new BranchInput(branch.address(), branch.neighborhood(),
									branch.municipalityId(), branch.latitude(), branch.longitude()))
							.toList()));
		return ResponseEntity.created(URI.create(MINE)).body(created);
	}

	@PutMapping("/contact")
	MyRegistrationView updateContact(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody BusinessContactRequest request, HttpServletRequest http) {
		return contact.update(userId(jwt), request.phone(), request.email(), InetAddress.ofLiteral(http.getRemoteAddr()));
	}

	@PostMapping("/changes")
	ResponseEntity<MyChangeView> requestChange(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody BusinessChangeRequest request) {
		return ResponseEntity.created(URI.create(MINE)).body(changes.request(userId(jwt), request.toInput()));
	}

	@PostMapping("/changes/{changeId}/cancel")
	ResponseEntity<Void> cancelChange(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID changeId) {
		changes.cancel(userId(jwt), changeId);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/quick-review")
	ResponseEntity<Void> quickReview(@AuthenticationPrincipal Jwt jwt) {
		registrations.requestQuickReview(userId(jwt));
		return ResponseEntity.noContent().build();
	}

	private static UUID userId(Jwt jwt) {
		String subject = jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(subject);
	}

}
