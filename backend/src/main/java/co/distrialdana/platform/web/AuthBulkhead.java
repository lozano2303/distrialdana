package co.distrialdana.platform.web;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Tope de peticiones de autenticación a la vez (hallazgo F-01 de las pruebas de ruptura). Cada una calcula Argon2:
 * unos 19 MiB de memoria y casi toda la CPU de la API mientras dura. Sin tope, unos 12 logins por segundo desde
 * muchas IPs llenaban la memoria y tomaban las conexiones de la base. Con el tope, a lo sumo {@code max-concurrent}
 * peticiones de autenticación usan la base a la vez; las que no consiguen turno en {@code max-wait} reciben 503.
 * <p>
 * Por defecto 1: con 4, en el plan KVM 2 los hashes se comían la CPU de la API y el catálogo subía a 224 ms de p95; con
 * 1, el catálogo aguanta lo mismo que sin logins (performance-testing.md, pruebas de ruptura). Un hash tarda unos
 * 50 ms, así que caben unos 20 logins por segundo, de sobra para el uso esperado.
 */
@Component
class AuthBulkhead {

	private final Semaphore permits;

	private final Duration maxWait;

	AuthBulkhead(@Value("${distrialdana.auth-bulkhead.max-concurrent:1}") int maxConcurrent,
			@Value("${distrialdana.auth-bulkhead.max-wait:1s}") Duration maxWait) {
		this.permits = new Semaphore(maxConcurrent, true);
		this.maxWait = maxWait;
	}

	/** Espera un turno a lo sumo {@code max-wait}. Si lo consigue, hay que devolverlo con {@link #leave()}. */
	boolean tryEnter() throws InterruptedException {
		return permits.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
	}

	void leave() {
		permits.release();
	}

}
