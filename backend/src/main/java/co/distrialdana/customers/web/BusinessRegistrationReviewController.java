package co.distrialdana.customers.web;

import java.net.InetAddress;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.customers.persistence.RegistrationStatus;
import co.distrialdana.customers.service.RegistrationReviewService;
import co.distrialdana.customers.service.RegistrationReviewService.BranchLink;
import co.distrialdana.customers.service.ReviewViews.RegistrationPage;
import co.distrialdana.customers.service.ReviewViews.ReviewView;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** La revisión de los registros del negocio, del lado del personal (contracts/06-customers.yaml, HU-CUS-002). */
@RestController
@RequestMapping("/api/v1/customers/business-registrations")
@PreAuthorize("hasAnyRole('sales_advisor', 'billing', 'admin')")
class BusinessRegistrationReviewController {

	private static final int MAX_PAGE_SIZE = 100;

	private final RegistrationReviewService reviews;

	BusinessRegistrationReviewController(RegistrationReviewService reviews) {
		this.reviews = reviews;
	}

	@GetMapping
	RegistrationPage list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status,
			@RequestParam(required = false) Integer agencyId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		if (status != null && Set.of(RegistrationStatus.values()).stream().noneMatch(s -> s.name().equals(status))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_status", "Estado no válido",
					"status es pending, new_customer, approved, rejected o revoked.");
		}
		return reviews.list(roles(jwt), status, agencyId, page, size);
	}

	@GetMapping("/{registrationId}")
	ResponseEntity<ReviewView> review(@PathVariable UUID registrationId) {
		ReviewView view = reviews.review(registrationId);
		return ResponseEntity.ok().eTag(RegistrationReviewService.tag(view.version())).body(view);
	}

	@PostMapping("/{registrationId}/approve")
	ResponseEntity<Void> approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID registrationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ApproveRequest request, HttpServletRequest http) {
		List<BranchLink> links = request.branches()
			.stream()
			.map(link -> new BranchLink(link.branchId(), link.customerId(), link.erpCode()))
			.toList();
		reviews.approve(userId(jwt), roles(jwt), registrationId, ifMatch, links, ip(http));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{registrationId}/send-to-credit")
	@PreAuthorize("hasAnyRole('sales_advisor', 'admin')")
	ResponseEntity<Void> sendToCredit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID registrationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest http) {
		reviews.sendToCredit(userId(jwt), registrationId, ifMatch, ip(http));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{registrationId}/reject")
	ResponseEntity<Void> reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID registrationId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody RejectRequest request, HttpServletRequest http) {
		reviews.reject(userId(jwt), registrationId, ifMatch, request.note(), ip(http));
		return ResponseEntity.noContent().build();
	}

	private static Set<String> roles(Jwt jwt) {
		List<String> roles = jwt.getClaimAsStringList("roles");
		return roles == null ? Set.of() : new HashSet<>(roles);
	}

	private static UUID userId(Jwt jwt) {
		String subject = jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(subject);
	}

	private static InetAddress ip(HttpServletRequest http) {
		return InetAddress.ofLiteral(http.getRemoteAddr());
	}

}
