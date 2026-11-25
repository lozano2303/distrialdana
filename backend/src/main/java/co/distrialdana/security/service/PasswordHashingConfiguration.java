package co.distrialdana.security.service;

import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Argon2id con 19 MiB de memoria, 2 iteraciones y paralelismo 1: el mínimo de OWASP (security-rules.md#autenticación).
 * El preset de Spring usa 16 MiB, por eso los parámetros van a mano. El hash queda como {argon2}…, y un cambio
 * futuro de algoritmo migra a cada usuario al iniciar sesión.
 */
@Configuration(proxyBeanMethods = false)
class PasswordHashingConfiguration {

	private static final int SALT_LENGTH = 16;

	private static final int HASH_LENGTH = 32;

	private static final int PARALLELISM = 1;

	private static final int MEMORY_KIB = 19 * 1024;

	private static final int ITERATIONS = 2;

	@Bean
	PasswordEncoder passwordEncoder() {
		Argon2PasswordEncoder argon2 = new Argon2PasswordEncoder(SALT_LENGTH, HASH_LENGTH, PARALLELISM, MEMORY_KIB,
				ITERATIONS);
		return new DelegatingPasswordEncoder("argon2", Map.of("argon2", argon2));
	}

}
