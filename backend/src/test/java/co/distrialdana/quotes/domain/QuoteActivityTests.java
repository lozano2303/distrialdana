package co.distrialdana.quotes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** RNF-CON-05: los límites de las cotizaciones por cuenta (12-ux-ui/quote-request.md). Sin base de datos. */
class QuoteActivityTests {

	private static final QuoteLimits LIMITS = new QuoteLimits(2, 3);

	private static QuoteActivity activity(int open, int cancelled) {
		return new QuoteActivity(open, cancelled, Map.of());
	}

	@Test
	void anotherQuoteFitsUntilTheOpenOnesOrTheCancellationsReachTheLimit() {
		assertThat(activity(1, 2).block(LIMITS)).isEmpty();
		assertThat(activity(2, 0).block(LIMITS)).contains(SubmitBlock.OPEN_QUOTES_LIMIT);
		assertThat(activity(0, 3).block(LIMITS)).contains(SubmitBlock.DAILY_CANCELLATIONS_LIMIT);
		assertThat(activity(2, 3).block(LIMITS)).contains(SubmitBlock.OPEN_QUOTES_LIMIT);
	}

	@Test
	void theCancellationsLeftNeverGoBelowZero() {
		assertThat(activity(0, 1).cancellationsLeft(LIMITS)).isEqualTo(2);
		// Puede cancelar las que tenía abiertas aunque ya llegó al límite
		assertThat(activity(0, 5).cancellationsLeft(LIMITS)).isZero();
	}

	@Test
	void whatIsInTheQuotesIsTakenFromTheCapOfTheCart() {
		UUID oats = UUID.randomUUID();
		QuoteActivity activity = new QuoteActivity(1, 0, Map.of(oats, 30));
		CartLimits cart = new CartLimits(50, 100);

		assertThat(cart.minusQuoted(activity.boxesOf(oats))).isEqualTo(new CartLimits(20, 100));
		assertThat(cart.minusQuoted(activity.boxesOf(UUID.randomUUID()))).isEqualTo(cart);
		// Si baja el tope, lo que ya se pidió se respeta
		assertThat(cart.minusQuoted(60).maxBoxes()).isZero();
	}

	@Test
	void onlyInReviewAndPricedAreOpen() {
		assertThat(QuoteStatus.values()).filteredOn(QuoteStatus::isOpen)
			.containsExactly(QuoteStatus.IN_REVIEW, QuoteStatus.PRICED);
	}

}
