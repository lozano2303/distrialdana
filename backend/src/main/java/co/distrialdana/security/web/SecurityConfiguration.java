package co.distrialdana.security.web;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Qué rutas son públicas. Todo lo demás pide sesión; mientras no exista el inicio de sesión,
 * esas rutas responden 401.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	static final String[] PUBLIC_AUTH = { "/api/v1/security/auth/register", "/api/v1/security/auth/activate",
			"/api/v1/security/auth/codes/resend" };

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http.authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, PUBLIC_AUTH)
			.permitAll()
			.requestMatchers("/actuator/health/**", "/error")
			.permitAll()
			.anyRequest()
			.authenticated())
			// Estas rutas no usan cookies ni sesión: no hay nada que un sitio ajeno pueda aprovechar.
			// La protección CSRF sigue activa para lo demás, y se revisa cuando llegue la cookie de renovación.
			.csrf(csrf -> csrf.ignoringRequestMatchers(PUBLIC_AUTH))
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable());
		return http.build();
	}

}
