package co.distrialdana.platform;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;

/**
 * Cuenta peticiones por llave con Bucket4j (TD-012). Los contadores viven en memoria: alcanza mientras la API corra
 * en un solo proceso; con varios, pasan a la base o a Redis.
 * <ul>
 * <li>Un contador que no se usa en una hora se olvida, y nunca se guardan más de 100.000: un ataque con muchas IP no
 * llena la memoria.</li>
 * <li>Usa el reloj de la aplicación, así las pruebas pueden adelantar el tiempo.</li>
 * <li>{@code distrialdana.rate-limit.enabled=false} lo apaga (las pruebas lo apagan, salvo las suyas).</li>
 * </ul>
 */
@Component
public class RateLimiter {

	private static final long MAX_COUNTERS = 100_000;

	private static final Duration FORGET_AFTER = Duration.ofHours(1);

	private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
		.maximumSize(MAX_COUNTERS)
		.expireAfterAccess(FORGET_AFTER)
		.build();

	private final boolean enabled;

	private final TimeMeter time;

	public RateLimiter(@Value("${distrialdana.rate-limit.enabled:true}") boolean enabled, Clock clock) {
		this.enabled = enabled;
		this.time = new ClockTimeMeter(clock);
	}

	/** Cuenta una petición. Si se pasó del límite, devuelve cuánto falta para poder volver a intentar. */
	public Optional<Duration> tryConsume(RateLimit limit, String key) {
		if (!enabled || key == null || key.isBlank()) {
			return Optional.empty();
		}
		String counter = limit.name() + ":" + key.strip().toLowerCase(Locale.ROOT);
		Bucket bucket = buckets.get(counter, ignored -> Bucket.builder()
			.addLimit(bandwidth -> bandwidth.capacity(limit.capacity()).refillIntervally(limit.capacity(), limit.period()))
			.withCustomTimePrecision(time)
			.build());
		ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
		if (probe.isConsumed()) {
			return Optional.empty();
		}
		// Se redondea hacia arriba: Retry-After va en segundos enteros
		long seconds = Math.max(1, (probe.getNanosToWaitForRefill() + 999_999_999L) / 1_000_000_000L);
		return Optional.of(Duration.ofSeconds(seconds));
	}

	/** Igual que {@link #tryConsume}, pero si se pasó lanza 429 con Retry-After. */
	public void check(RateLimit limit, String key) {
		tryConsume(limit, key).ifPresent(wait -> {
			throw tooManyRequests(wait);
		});
	}

	public static ApiException tooManyRequests(Duration wait) {
		return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests", "Demasiadas solicitudes",
				"Hiciste demasiadas solicitudes seguidas. Espera unos minutos y vuelve a intentarlo.", wait);
	}

	/** El tiempo de Bucket4j sale del Clock de la aplicación. */
	private record ClockTimeMeter(Clock clock) implements TimeMeter {

		@Override
		public long currentTimeNanos() {
			Instant now = clock.instant();
			return now.getEpochSecond() * 1_000_000_000L + now.getNano();
		}

		@Override
		public boolean isWallClockBased() {
			return true;
		}

	}

}
