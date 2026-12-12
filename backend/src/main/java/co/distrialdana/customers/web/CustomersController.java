package co.distrialdana.customers.web;

import java.net.InetAddress;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.customers.service.CustomerBranchService;
import co.distrialdana.customers.service.CustomerQueryService;
import co.distrialdana.customers.service.CustomerQueryService.CustomerPage;
import co.distrialdana.customers.service.CustomerQueryService.CustomerDetail;
import co.distrialdana.customers.service.CustomerQueryService.Filter;
import co.distrialdana.customers.service.CustomerQueryService.Sort;
import co.distrialdana.platform.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Consultar los clientes (contracts/06-customers.yaml, HU-CUS-001). Los datos son solo lectura: vienen del ERP
 * (CA3). El administrador, además, ve la cuenta (HU-CUS-006) y deshabilita la sucursal (HU-CUS-007). El coordinador de
 * mercadeo entra cuando exista su rol (Q-002).
 */
@RestController
@RequestMapping("/api/v1/customers/customers")
@PreAuthorize("hasAnyRole('sales_advisor', 'admin')")
class CustomersController {

	private static final int MAX_PAGE_SIZE = 100;

	private final CustomerQueryService customers;

	private final CustomerBranchService branches;

	CustomersController(CustomerQueryService customers, CustomerBranchService branches) {
		this.customers = customers;
		this.branches = branches;
	}

	@GetMapping
	CustomerPage search(@RequestParam(required = false) String q, @RequestParam(required = false) Integer agencyId,
			@RequestParam(required = false) Boolean active, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String sort) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_page", "Página no válida",
					"page empieza en 0 y size va de 1 a 100.");
		}
		if (q != null && q.length() > CustomerQueryService.MAX_QUERY_LENGTH) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_query", "La búsqueda es muy larga",
					"q tiene hasta 100 caracteres.");
		}
		return customers.search(new Filter(q, agencyId, active), Sort.parse(sort), page, size);
	}

	@GetMapping("/{customerId}")
	CustomerDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID customerId) {
		List<String> roles = jwt.getClaimAsStringList("roles");
		return customers.find(customerId, roles != null && roles.contains("admin"))
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "customer_not_found", "No encontramos el cliente",
					"El cliente no existe."));
	}

	@PostMapping("/{customerId}/branch/disable")
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<Void> disableBranch(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID customerId,
			@Valid @RequestBody BranchStatusRequest request, HttpServletRequest http) {
		branches.disable(userId(jwt), customerId, request.reason(), request.syncErp(), ip(http));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{customerId}/branch/enable")
	@PreAuthorize("hasRole('admin')")
	ResponseEntity<Void> enableBranch(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID customerId,
			@Valid @RequestBody BranchStatusRequest request, HttpServletRequest http) {
		branches.enable(userId(jwt), customerId, request.reason(), request.syncErp(), ip(http));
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

	private static InetAddress ip(HttpServletRequest http) {
		return InetAddress.ofLiteral(http.getRemoteAddr());
	}

}
