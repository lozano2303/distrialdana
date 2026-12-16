package co.distrialdana;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Reloj de pruebas que se puede adelantar, para probar vencimientos sin esperar. */
public final class MutableClock extends Clock {

	private Instant now;

	public MutableClock(Instant start) {
		this.now = start;
	}

	public void advance(Duration duration) {
		now = now.plus(duration);
	}

	public void set(Instant instant) {
		now = instant;
	}

	@Override
	public Instant instant() {
		return now;
	}

	@Override
	public ZoneId getZone() {
		return ZoneOffset.UTC;
	}

	/** El mismo instante en otra zona: sigue a este reloj cuando se adelanta. */
	@Override
	public Clock withZone(ZoneId zone) {
		return new Zoned(this, zone);
	}

	private static final class Zoned extends Clock {

		private final MutableClock source;

		private final ZoneId zone;

		Zoned(MutableClock source, ZoneId zone) {
			this.source = source;
			this.zone = zone;
		}

		@Override
		public Instant instant() {
			return source.instant();
		}

		@Override
		public ZoneId getZone() {
			return zone;
		}

		@Override
		public Clock withZone(ZoneId other) {
			return source.withZone(other);
		}

	}

}
