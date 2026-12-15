package co.distrialdana.quotes.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import co.distrialdana.quotes.domain.QuotePricing.PriceLine;
import co.distrialdana.quotes.domain.QuotePricing.Priced;

/** HU-QUO-003: el total es la suma de los renglones con el IVA redondeado al peso (12-ux-ui/quote-pricing.md#reglas). */
class QuotePricingTests {

	private static final BigDecimal NINETEEN = new BigDecimal("19.00");

	private static final QuoteItem OATS = item(1, "Galletas de avena", 2);

	private static final QuoteItem SOAP = item(2, "Jabón de barra", 1);

	private static QuoteItem item(long id, String description, int boxes) {
		return new QuoteItem(id, UUID.randomUUID(), "R-" + id, description, 12, boxes, null, null);
	}

	private static PriceLine line(long id, String price) {
		return new PriceLine(id, new BigDecimal(price));
	}

	@Test
	void theTotalIsTheSumOfTheLinesWithTheirTax() {
		Priced priced = QuotePricing.price(List.of(OATS, SOAP), List.of(line(1, "45000.00"), line(2, "38000")),
				NINETEEN);

		assertThat(priced.lineTotals()).containsEntry(1L, new BigDecimal("90000.00"))
			.containsEntry(2L, new BigDecimal("38000.00"));
		assertThat(priced.pricesPerBox()).containsEntry(2L, new BigDecimal("38000.00"));
		assertThat(priced.subtotal()).isEqualTo(new BigDecimal("128000.00"));
		assertThat(priced.tax()).isEqualTo(new BigDecimal("24320.00"));
		assertThat(priced.total()).isEqualTo(new BigDecimal("152320.00"));
		assertThat(priced.taxRate()).isEqualTo(NINETEEN);
	}

	@Test
	void theTaxIsRoundedToThePeso() {
		QuoteItem one = item(1, "Galletas de avena", 1);

		assertThat(QuotePricing.price(List.of(one), List.of(line(1, "12345")), NINETEEN).tax())
			.isEqualTo(new BigDecimal("2346.00"));
		assertThat(QuotePricing.price(List.of(one), List.of(line(1, "10")), new BigDecimal("5.00")).tax())
			.isEqualTo(new BigDecimal("1.00"));
		assertThat(QuotePricing.price(List.of(one), List.of(line(1, "10")), new BigDecimal("0.00")).total())
			.isEqualTo(new BigDecimal("10.00"));
	}

	@Test
	void everyLineNeedsItsPriceOnce() {
		assertRejected(List.of(line(1, "45000")), "Falta el precio de Jabón de barra.");
		assertRejected(List.of(line(1, "45000"), line(2, "1"), line(1, "2")),
				"El precio de Galletas de avena viene dos veces.");
		assertRejected(List.of(line(1, "45000"), line(2, "1"), line(9, "2")), "El renglón 9 no es de esta cotización.");
	}

	@Test
	void aPriceIsWholePesosAboveZero() {
		assertRejected(List.of(line(1, "0"), line(2, "1")), "El precio de Galletas de avena debe ser mayor que cero.");
		assertRejected(List.of(line(1, "-5"), line(2, "1")), "El precio de Galletas de avena debe ser mayor que cero.");
		assertRejected(List.of(line(1, "45000.50"), line(2, "1")),
				"El precio de Galletas de avena va en pesos enteros, sin centavos.");
	}

	private static void assertRejected(List<PriceLine> lines, String detail) {
		assertThatThrownBy(() -> QuotePricing.price(List.of(OATS, SOAP), lines, NINETEEN))
			.isInstanceOf(QuotePricing.PricesRejected.class)
			.hasMessage(detail);
	}

}
