package co.distrialdana.quotes.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * El precio de una cotización (HU-QUO-003, 12-ux-ui/quote-pricing.md#reglas). El asesor pone el precio por caja de
 * cada renglón, en pesos enteros y sin IVA; el renglón es cajas × precio, el subtotal su suma, el IVA el subtotal por
 * el porcentaje redondeado al peso, y el total la suma de los dos.
 */
public final class QuotePricing {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private QuotePricing() {
	}

	/** El precio que el asesor puso a un renglón. */
	public record PriceLine(long quoteItemId, BigDecimal pricePerBox) {
	}

	/** Lo que queda guardado: cada renglón y los montos, con dos decimales como el dinero del contrato. */
	public record Priced(Map<Long, BigDecimal> pricesPerBox, Map<Long, BigDecimal> lineTotals, BigDecimal subtotal,
			BigDecimal tax, BigDecimal total, BigDecimal taxRate) {

		public Priced {
			pricesPerBox = Map.copyOf(pricesPerBox);
			lineTotals = Map.copyOf(lineTotals);
		}

	}

	/** Los precios no se pueden guardar; el mensaje dice por qué. */
	public static final class PricesRejected extends RuntimeException {

		private static final long serialVersionUID = 1L;

		PricesRejected(String detail) {
			super(detail);
		}

	}

	/**
	 * @param items los renglones de la cotización
	 * @param lines un precio por renglón, todos y una vez cada uno
	 * @param taxRate el porcentaje de IVA, por ejemplo 19.00
	 */
	public static Priced price(List<QuoteItem> items, List<PriceLine> lines, BigDecimal taxRate) {
		Map<Long, QuoteItem> byId = new LinkedHashMap<>();
		items.forEach(item -> byId.put(item.quoteItemId(), item));
		Map<Long, BigDecimal> prices = new HashMap<>();
		for (PriceLine line : lines) {
			QuoteItem item = byId.get(line.quoteItemId());
			if (item == null) {
				throw new PricesRejected("El renglón " + line.quoteItemId() + " no es de esta cotización.");
			}
			if (prices.containsKey(item.quoteItemId())) {
				throw new PricesRejected("El precio de " + item.description() + " viene dos veces.");
			}
			BigDecimal price = line.pricePerBox();
			if (price == null || price.signum() <= 0) {
				throw new PricesRejected("El precio de " + item.description() + " debe ser mayor que cero.");
			}
			if (price.stripTrailingZeros().scale() > 0) {
				throw new PricesRejected("El precio de " + item.description() + " va en pesos enteros, sin centavos.");
			}
			prices.put(item.quoteItemId(), money(price));
		}
		Map<Long, BigDecimal> lineTotals = new HashMap<>();
		BigDecimal subtotal = money(BigDecimal.ZERO);
		for (QuoteItem item : byId.values()) {
			BigDecimal price = prices.get(item.quoteItemId());
			if (price == null) {
				throw new PricesRejected("Falta el precio de " + item.description() + ".");
			}
			BigDecimal lineTotal = money(price.multiply(BigDecimal.valueOf(item.boxes())));
			lineTotals.put(item.quoteItemId(), lineTotal);
			subtotal = subtotal.add(lineTotal);
		}
		BigDecimal tax = money(subtotal.multiply(taxRate).divide(HUNDRED, 0, RoundingMode.HALF_UP));
		return new Priced(prices, lineTotals, subtotal, tax, subtotal.add(tax),
				taxRate.setScale(2, RoundingMode.UNNECESSARY));
	}

	private static BigDecimal money(BigDecimal value) {
		return value.setScale(2, RoundingMode.UNNECESSARY);
	}

}
