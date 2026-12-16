package co.distrialdana.security.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import co.distrialdana.security.service.AccessTokens;
import co.distrialdana.security.service.OpenSessions;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Qué rutas son públicas y cómo se valida el token de acceso (Bearer, JWT HS256). Los roles del token se vuelven
 * ROLE_x para Spring Security, y cada controlador pide el suyo con {@code @PreAuthorize("hasRole('x')")}.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfiguration {

	static final String[] PUBLIC_AUTH = { "/api/v1/security/auth/register", "/api/v1/security/auth/activate",
			"/api/v1/security/auth/codes/resend", "/api/v1/security/auth/login", "/api/v1/security/auth/google", "/api/v1/security/auth/refresh",
			"/api/v1/security/auth/password-reset", "/api/v1/security/auth/password-reset/confirm" };

	@Bean
	JwtDecoder jwtDecoder(AccessTokens accessTokens, OpenSessions openSessions) {
		// Además de la firma y el vencimiento, la sesión debe seguir abierta (ADR-006)
		return token -> {
			Jwt jwt = accessTokens.decode(token);
			String sessionId = jwt.getId();
			if (sessionId == null || !openSessions.isOpen(UUID.fromString(sessionId))) {
				throw new BadJwtException("La sesión se cerró");
			}
			return jwt;
		};
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
		roles.setAuthoritiesClaimName(AccessTokens.ROLES_CLAIM);
		roles.setAuthorityPrefix("ROLE_");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(roles);

		http.authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, PUBLIC_AUTH)
			.permitAll()
			.requestMatchers(HttpMethod.GET, "/api/v1/security/legal-documents/current")
			.permitAll()
			// Departamentos y municipios: los formularios los usan antes de iniciar sesión. La cobertura de las agencias
			// activas la muestra Contacto (contracts/04-locations.yaml)
			.requestMatchers(HttpMethod.GET, "/api/v1/locations/departments", "/api/v1/locations/municipalities",
					"/api/v1/locations/coverage")
			.permitAll()
			// El catálogo público se ve sin sesión; con sesión, el detalle trae las cajas (contracts/05-catalog.yaml)
			.requestMatchers(HttpMethod.GET, "/api/v1/catalog/lines", "/api/v1/catalog/lines/showcase", "/api/v1/catalog/partners",
					"/api/v1/catalog/products", "/api/v1/catalog/products/*", "/api/v1/catalog/product-pages/*")
			.permitAll()
			// Los avisos de la pasarela de pagos: valen por su firma, no por una sesión (contracts/07-quotes.yaml)
			.requestMatchers(HttpMethod.POST, "/api/v1/quotes/payments/webhooks/*")
			.permitAll()
			.requestMatchers("/actuator/health/**", "/error")
			.permitAll()
			// El tiempo real autentica dentro de STOMP, en el CONNECT (07-api/realtime.md)
			.requestMatchers(HttpMethod.GET, "/ws")
			.permitAll()
			.anyRequest()
			.authenticated())
			.oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
				.authenticationEntryPoint(unauthorized())
				.accessDeniedHandler(forbidden()))
			// La API no usa cookies de sesión: las rutas piden Authorization: Bearer, que otro sitio no puede poner.
			// La única cookie (la de renovación) solo viaja a /auth, con SameSite=Strict y X-Requested-With.
			.csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"))
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized()).accessDeniedHandler(forbidden()))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable());
		return http.build();
	}

	private static AuthenticationEntryPoint unauthorized() {
		return (request, response, ex) -> {
			response.setHeader("WWW-Authenticate", "Bearer");
			problem(response, HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"Falta el token de acceso, no es válido o ya venció.");
		};
	}

	private static AccessDeniedHandler forbidden() {
		return (request, response, ex) -> problem(response, HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso",
				"Tu rol no puede hacer esto.");
	}

	/** Problem Details escrito a mano: estos errores pasan antes de llegar a los controladores. */
	private static void problem(HttpServletResponse response, HttpStatus status, String code, String title,
			String detail) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		String json = "{\"type\":\"https://example.com/problems/" + code + "\",\"title\":\"" + title + "\",\"status\":"
				+ status.value() + ",\"detail\":\"" + detail + "\",\"code\":\"" + code + "\"}";
		response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
	}

}
