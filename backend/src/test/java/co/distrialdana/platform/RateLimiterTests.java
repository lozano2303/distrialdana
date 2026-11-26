package co.distrialdana.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import co.distrialdana.MutableClock;

class RateLimiterTests {

	private static final RateLimit TWO_PER_MINUTE = new RateLimit("prueba", 2, Duration.ofMinutes(1));

	private final MutableClock clock = new MutableClock(Instant.parse("2026-11-26T15:00:00Z"));

	@Test
	void theLimitResetsAfterThePeriod() {
		RateLimiter limiter = new RateLimiter(true, clock);

		assertThat(limiter.tryConsume(TWO_PER_MINUTE, "203.0.113.1")).isEmpty();
		assertThat(limiter.tryConsume(TWO_PER_MINUTE, "203.0.113.1")).isEmpty();
		assertThat(limiter.tryConsume(TWO_PER_MINUTE, "203.0.113.1")).hasValue(Duration.ofSeconds(60));
		assertThat(limiter.tryConsume(TWO_PER_MINUTE, "203.0.113.2")).isEmpty();

		clock.advance(Duration.ofSeconds(45));
		assertThat(limiter.tryConsume(TWO_PER_MINUTE, "203.0.113.1")).hasValue(Duration.ofSeconds(15));
		clock.advance(Duration.ofSeconds(15));
		assertThat(limiter.tryConsume(TWO_PER_MINUTE, "203.0.113.1")).isEmpty();
	}

	@Test
	void emailsCountTheSameWithAnyCase() {
		RateLimiter limiter = new RateLimiter(true, clock);
		limiter.tryConsume(TWO_PER_MINUTE, "Laura@Example.com");
		limiter.tryConsume(TWO_PER_MINUTE, " laura@example.com ");

		assertThatThrownBy(() -> limiter.check(TWO_PER_MINUTE, "LAURA@EXAMPLE.COM"))
			.isInstanceOfSatisfying(ApiException.class, ex -> {
				assertThat(ex.getStatus().value()).isEqualTo(429);
				assertThat(ex.getCode()).isEqualTo("too_many_requests");
				assertThat(ex.getRetryAfter()).hasValue(Duration.ofSeconds(60));
			});
	}

	@Test
	void turnedOffOrWithoutKeyItNeverLimits() {
		RateLimiter off = new RateLimiter(false, clock);
		RateLimiter on = new RateLimiter(true, clock);
		for (int i = 0; i < 5; i++) {
			assertThat(off.tryConsume(TWO_PER_MINUTE, "203.0.113.1")).isEmpty();
			assertThat(on.tryConsume(TWO_PER_MINUTE, " ")).isEmpty();
		}
	}

}
