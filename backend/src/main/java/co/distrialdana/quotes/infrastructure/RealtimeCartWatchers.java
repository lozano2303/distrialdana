package co.distrialdana.quotes.infrastructure;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.CartWatchers;
import co.distrialdana.realtime.RealtimeSignals;

/** Avisa al proceso de tiempo real (ADR-016). */
@Component
class RealtimeCartWatchers implements CartWatchers {

	private final RealtimeSignals signals;

	RealtimeCartWatchers(RealtimeSignals signals) {
		this.signals = signals;
	}

	@Override
	public void changed(UUID userId, long version) {
		signals.notify("cart_changed", Map.of("userId", userId.toString(), "version", String.valueOf(version)));
	}

}
