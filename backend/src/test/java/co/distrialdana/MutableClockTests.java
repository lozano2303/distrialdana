package co.distrialdana;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

class MutableClockTests {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	@Test
	void theDateInColombiaIsStillYesterdayAtFourInTheMorningUtc() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-16T04:19:00Z"));

		assertThat(LocalDate.now(clock.withZone(BOGOTA))).isEqualTo(LocalDate.parse("2026-12-15"));
	}

	@Test
	void aClockInAnotherZoneFollowsTheOriginalWhenItMoves() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-16T04:19:00Z"));
		var colombia = clock.withZone(BOGOTA);

		clock.advance(Duration.ofHours(1));

		assertThat(colombia.instant()).isEqualTo(Instant.parse("2026-12-16T05:19:00Z"));
		assertThat(LocalDate.now(colombia)).isEqualTo(LocalDate.parse("2026-12-16"));
	}

}
