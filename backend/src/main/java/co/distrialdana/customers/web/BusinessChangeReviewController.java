package co.distrialdana.customers.web;

import java.net.InetAddress;
import java.util.Arrays;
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

import co.distrialdana.customers.persistence.BusinessChangeStatus;
import co.distrialdana.customers.service.BusinessChangeReviewService;
import co.distrialdana.customers.service.BusinessChangeReviewService.Approval;
import co.distrialdana.customers.service.ChangeViews.ChangePage;
import co.distrialdana.customers.service.ChangeViews.ChangeReviewView;
import co.distrialdana.customers.service.RegistrationReviewService;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** La revisión de los cambios del negocio, del lado del personal (contracts/06-customers.yaml, HU-CUS-005). */
@RestController
@RequestMapping("/api/v1/customers/business-changes")
@PreAuthorize("hasAnyRole('sales_advisor', 'billing', 'admin')")
class BusinessChangeReviewController {

	private static final int MAX_PAGE_SIZE = 100;

	private final BusinessChangeReviewService reviews;

	BusinessChangeReviewController(BusinessChangeReviewService reviews) {
		this.reviews = reviews;
	}

	@GetMapping
	ChangePage list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status,
			@RequestParam(required = false) Integer agencyId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		return reviews.list(roles(jwt), status(status), agencyId, page, size);
	}

	@GetMapping("/{changeId}")
	ResponseEntity<ChangeReviewView> review(@PathVariable UUID changeId) {
		ChangeReviewView view = reviews.review(changeId);
		return ResponseEntity.ok().eTag(RegistrationReviewService.tag(view.version())).body(view);
	}

	@PostMapping("/{changeId}/approve")
	ResponseEntity<Void> approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID changeId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ApproveChangeRequest request, HttpServletRequest http) {
		reviews.approve(userId(jwt), roles(jwt), changeId, ifMatch,
				new Approval(request.syncErp(), request.customerId(), request.erpCode()), ip(http));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{changeId}/send-to-credit")
	@PreAuthorize("hasAnyRole('sales_advisor', 'admin')")
	ResponseEntity<Void> sendToCredit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID changeId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest http) {
		reviews.sendToCredit(userId(jwt), changeId, ifMatch, ip(http));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{changeId}/reject")
	ResponseEntity<Void> reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID changeId,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody RejectRequest request, HttpServletRequest http) {
		reviews.reject(userId(jwt), roles(jwt), changeId, ifMatch, request.note(), ip(http));
		return ResponseEntity.noContent().build();
	}

	private static BusinessChangeStatus status(String status) {
		if (status == null) {
			return null;
		}
		return Arrays.stream(BusinessChangeStatus.values())
			.filter(candidate -> candidate.name().equals(status))
			.findFirst()
			.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "invalid_status", "Estado no válido",
					"status es pending, new_customer, approved, rejected o cancelled."));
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
