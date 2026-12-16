package co.distrialdana.quotes.api;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.quotes.application.MyOrders;
import co.distrialdana.quotes.application.OrderView;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Los pedidos y las formas de pago (07-api/contracts/07-quotes.yaml, HU-QUO-004). El pedido nace al confirmar la
 * cotización, en {@link QuotesController}.
 */
@RestController
class OrdersController {

	static final String ORDERS = "/api/v1/quotes/orders";

	private final MyOrders orders;

	OrdersController(MyOrders orders) {
		this.orders = orders;
	}

	record MethodBody(String code, String name, boolean isOnline) {
	}

	record MethodsBody(List<MethodBody> items) {

		MethodsBody {
			items = List.copyOf(items);
		}

	}

	/** El cliente del pedido, el asesor que cotizó la cotización y el administrador. */
	@GetMapping(ORDERS + "/{orderId}")
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor', 'admin')")
	OrderBody see(Authentication auth, @PathVariable UUID orderId, HttpServletResponse response) {
		MyOrders.Viewer viewer = QuotesController.has(auth, "ROLE_customer") ? MyOrders.Viewer.CUSTOMER
				: QuotesController.has(auth, "ROLE_admin") ? MyOrders.Viewer.ADMIN : MyOrders.Viewer.ADVISOR;
		return body(orders.see(QuotesController.userId(auth), viewer, orderId), response);
	}

	@PostMapping(ORDERS + "/{orderId}/delivery-address/confirm")
	@PreAuthorize("hasRole('sales_advisor')")
	OrderBody confirmDelivery(Authentication auth, @PathVariable UUID orderId, HttpServletResponse response) {
		return body(orders.confirmDelivery(QuotesController.userId(auth), orderId), response);
	}

	@GetMapping("/api/v1/quotes/payment-methods")
	@PreAuthorize("isAuthenticated()")
	MethodsBody paymentMethods() {
		return new MethodsBody(orders.paymentMethods()
			.stream()
			.map(method -> new MethodBody(method.method().code(), method.name(), method.online()))
			.toList());
	}

	private static OrderBody body(OrderView view, HttpServletResponse response) {
		response.setHeader(HttpHeaders.ETAG, "\"" + view.order().version() + "\"");
		return OrderBody.of(view);
	}

}
