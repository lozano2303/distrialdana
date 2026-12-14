package co.distrialdana.catalog.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import co.distrialdana.catalog.application.StockWatchers;
import co.distrialdana.catalog.domain.StockItem;
import co.distrialdana.realtime.RealtimeSignals;

/**
 * Avisa al proceso de tiempo real (ADR-016): un aviso por agencia con sus presentaciones, no uno por presentación, porque
 * PostgreSQL confirma de a una las transacciones que avisan.
 */
@Component
class RealtimeStockWatchers implements StockWatchers {

	/** Cada id ocupa 37 caracteres, y un aviso acepta menos de 8000. */
	private static final int PER_SIGNAL = 100;

	private final RealtimeSignals signals;

	RealtimeStockWatchers(RealtimeSignals signals) {
		this.signals = signals;
	}

	@Override
	public void changed(Collection<StockItem> items) {
		Map<Integer, List<UUID>> byAgency = items.stream()
			.distinct()
			.collect(Collectors.groupingBy(StockItem::agencyId, TreeMap::new,
					Collectors.mapping(StockItem::presentationId, Collectors.toList())));
		byAgency.forEach((agencyId, presentations) -> {
			for (int from = 0; from < presentations.size(); from += PER_SIGNAL) {
				List<UUID> some = presentations.subList(from, Math.min(from + PER_SIGNAL, presentations.size()));
				signals.notify("stock_changed", Map.of("agencyId", agencyId.toString(), "presentationIds",
						some.stream().map(UUID::toString).collect(Collectors.joining(","))));
			}
		});
	}

}
