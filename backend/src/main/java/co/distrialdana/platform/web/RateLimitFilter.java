package co.distrialdana.platform.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import co.distrialdana.platform.ClientNetwork;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Límite general de peticiones a la API por IP (RNF-SEG-11, TD-012). Va antes que la seguridad: una IP que se pasa
 * no le cuesta a la API ni validar el token. Cloudflare pone otro límite delante, en producción.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class RateLimitFilter extends OncePerRequestFilter {

	private final RateLimiter limiter;

	RateLimitFilter(RateLimiter limiter) {
		this.limiter = limiter;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith("/api/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<Duration> wait = limiter.tryConsume(RateLimit.API_PER_IP, ClientNetwork.of(request.getRemoteAddr()));
		if (wait.isEmpty()) {
			chain.doFilter(request, response);
			return;
		}
		// Problem Details escrito a mano: esto pasa antes de llegar a los controladores
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait.get().toSeconds()));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		String json = "{\"type\":\"https://example.com/problems/too-many-requests\",\"title\":\"Demasiadas solicitudes\","
				+ "\"status\":429,\"detail\":\"Hiciste demasiadas solicitudes seguidas. Espera un momento.\","
				+ "\"code\":\"too_many_requests\"}";
		response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
	}

}
