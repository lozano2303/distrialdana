package co.distrialdana.customers.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.customers.service.CustomerQueryService;
import co.distrialdana.customers.service.CustomerQueryService.CustomerPage;
import co.distrialdana.customers.service.CustomerQueryService.CustomerView;
import co.distrialdana.customers.service.CustomerQueryService.Filter;
import co.distrialdana.customers.service.CustomerQueryService.Sort;
import co.distrialdana.platform.ApiException;

/**
 * Consultar los clientes (contracts/06-customers.yaml, HU-CUS-001). Solo lectura: los datos vienen del ERP (CA3). El
 * coordinador de mercadeo entra cuando exista su rol (Q-002).
 */
@RestController
@RequestMapping("/api/v1/customers/customers")
@PreAuthorize("hasAnyRole('sales_advisor', 'admin')")
class CustomersController {

	private static final int MAX_PAGE_SIZE = 100;

	private final CustomerQueryService customers;

	CustomersController(CustomerQueryService customers) {
		this.customers = customers;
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
	CustomerView get(@PathVariable UUID customerId) {
		return customers.find(customerId)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "customer_not_found", "No encontramos el cliente",
					"El cliente no existe."));
	}

}
