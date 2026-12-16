package co.distrialdana.quotes.infrastructure;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.catalog.CartStock;
import co.distrialdana.quotes.application.Stock;
import co.distrialdana.quotes.domain.StockLine;

/** El stock y las reservas, desde catalog. */
@Component
class CatalogStock implements Stock {

	private final CartStock stock;

	CatalogStock(CartStock stock) {
		this.stock = stock;
	}

	@Override
	public Map<UUID, Integer> reserve(UUID cartId, UUID userId, int agencyId, Map<UUID, Integer> wanted,
			Set<UUID> changed, Duration duration) {
		return stock.reserve(cartId, userId, agencyId, wanted, changed, duration);
	}

	@Override
	public void release(UUID cartId) {
		stock.release(cartId);
	}

	@Override
	public void release(UUID cartId, UUID presentationId) {
		stock.release(cartId, presentationId);
	}

	@Override
	public void moveToCart(UUID quoteId, UUID cartId, Duration duration) {
		stock.moveToCart(quoteId, cartId, duration);
	}

	@Override
	public void moveToReview(UUID cartId, UUID quoteId) {
		stock.moveToReview(cartId, quoteId);
	}

	@Override
	public void releaseQuote(UUID quoteId) {
		stock.releaseQuote(quoteId);
	}

	@Override
	public void sellQuote(UUID quoteId) {
		stock.sellQuote(quoteId);
	}

	@Override
	public boolean isInCatalog(UUID presentationId) {
		return stock.isVisible(presentationId);
	}

	@Override
	public List<StockLine> lines(UUID cartId, Integer agencyId, Set<UUID> presentationIds) {
		return stock.lines(cartId, agencyId, presentationIds)
			.stream()
			.map(line -> new StockLine(line.presentationId(), line.reference(), line.productSlug(), line.productName(),
					line.shortName(), line.unitsPerBox(), line.imageUrl(), line.visible(), line.reservedBoxes(),
					line.reservedUntil(), line.availableBoxes()))
			.toList();
	}

}
