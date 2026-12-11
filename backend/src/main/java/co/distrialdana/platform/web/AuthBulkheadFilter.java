package co.distrialdana.platform.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Pone las peticiones que calculan Argon2 detrás de {@link AuthBulkhead}. Va después del límite por IP y antes que
 * la seguridad y los controladores: la petición que no consigue turno no toca la base. Así el catálogo siempre tiene
 * conexiones, aunque lleguen logins desde muchas IPs (hallazgo F-01 de las pruebas de ruptura).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
class AuthBulkheadFilter extends OncePerRequestFilter {

	private static final String AUTH = "/api/v1/security/auth/";

	/** Las de la sesión que no calculan Argon2: el token de renovación va con SHA-256. */
	private static final Set<String> CHEAP_AUTH = Set.of(AUTH + "refresh", AUTH + "logout");

	/** Con sesión, pero piden la contraseña o un código. */
	private static final Set<String> HASHING_ME = Set.of("/api/v1/security/me/password", "/api/v1/security/me/email",
			"/api/v1/security/me/email/confirm");

	private static final long RETRY_AFTER_SECONDS = 2;

	private final AuthBulkhead bulkhead;

	AuthBulkheadFilter(AuthBulkhead bulkhead) {
		this.bulkhead = bulkhead;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		if (!HttpMethod.POST.matches(request.getMethod())) {
			return true;
		}
		String path = request.getRequestURI();
		boolean auth = path.startsWith(AUTH) && !CHEAP_AUTH.contains(path);
		return !auth && !HASHING_ME.contains(path);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean entered;
		try {
			entered = bulkhead.tryEnter();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			entered = false;
		}
		if (!entered) {
			busy(response);
			return;
		}
		try {
			chain.doFilter(request, response);
		}
		finally {
			bulkhead.leave();
		}
	}

	private static void busy(HttpServletResponse response) throws IOException {
		// Problem Details escrito a mano: esto pasa antes de llegar a los controladores
		response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
		response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(RETRY_AFTER_SECONDS));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		String json = "{\"type\":\"https://example.com/problems/service-busy\",\"title\":\"Estamos atendiendo muchos ingresos\","
				+ "\"status\":503,\"detail\":\"Hay muchas personas ingresando al mismo tiempo. Intenta de nuevo en unos segundos.\","
				+ "\"code\":\"service_busy\"}";
		response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
	}

}
