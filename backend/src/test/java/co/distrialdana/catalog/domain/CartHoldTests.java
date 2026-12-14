package co.distrialdana.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class CartHoldTests {

	private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");

	private static final UUID OATS = UUID.randomUUID();

	private static final UUID SOAP = UUID.randomUUID();

	private static CartHold hold(long secondsLeft) {
		return new CartHold(1, NOW.plusSeconds(secondsLeft), Map.of(OATS, 2));
	}

	@Test
	void whileItLivesOnlyWhatChangedIsChecked() {
		assertThat(hold(60).toAllocate(1, Set.of(OATS, SOAP), Set.of(SOAP), NOW)).containsExactly(SOAP);
		assertThat(hold(60).toAllocate(1, Set.of(OATS), Set.of(), NOW)).isEmpty();
		// Lo que se quitó del carrito no se revisa
		assertThat(hold(60).toAllocate(1, Set.of(OATS), Set.of(SOAP), NOW)).isEmpty();
	}

	@Test
	void onceItExpiredOrTheAgencyChangedEverythingIsCheckedAgain() {
		Set<UUID> all = Set.of(OATS, SOAP);
		assertThat(hold(-1).toAllocate(1, all, Set.of(SOAP), NOW)).isEqualTo(all);
		assertThat(hold(60).toAllocate(2, all, Set.of(SOAP), NOW)).isEqualTo(all);
		assertThat(new CartHold(1, NOW.plusSeconds(60), Map.of()).toAllocate(1, all, Set.of(), NOW)).isEqualTo(all);
	}

	/** Con pocos segundos podría vencer mientras se renueva, y otro cliente tomaría las mismas cajas. */
	@Test
	void almostExpiredIsTreatedAsExpired() {
		assertThat(hold(10).isRenewable(1, NOW)).isFalse();
		assertThat(hold(11).isRenewable(1, NOW)).isTrue();
	}

	/** Cada bloqueo espera por su cuenta: varias esperas seguidas pueden gastarse el margen. */
	@Test
	void afterWaitingThereMustBeTimeLeftToRenew() {
		assertThat(hold(6).isStillSafe(NOW)).isTrue();
		assertThat(hold(5).isStillSafe(NOW)).isFalse();
	}

	@Test
	void aLowerStockDoesNotTakeAwayWhatIsReserved() {
		assertThat(hold(60).orOwn(Map.of(OATS, -3, SOAP, 4), 1, NOW)).isEqualTo(Map.of(OATS, 2, SOAP, 4));
		assertThat(hold(60).orOwn(Map.of(OATS, 9), 1, NOW)).isEqualTo(Map.of(OATS, 9));
		// Vencida o de otra agencia, no cuenta
		assertThat(hold(0).orOwn(Map.of(OATS, 1), 1, NOW)).isEqualTo(Map.of(OATS, 1));
		assertThat(hold(60).orOwn(Map.of(OATS, 1), 2, NOW)).isEqualTo(Map.of(OATS, 1));
	}

	@Test
	void nobodyGetsMoreThanThereIs() {
		assertThat(CartHold.allocate(Set.of(OATS, SOAP), Map.of(OATS, 5, SOAP, 2), Map.of(OATS, 3, SOAP, 9)))
			.isEqualTo(Map.of(OATS, 3, SOAP, 2));
		// Sin fila de stock, o con más reservado que stock, no hay
		assertThat(CartHold.allocate(Set.of(OATS, SOAP), Map.of(OATS, 5, SOAP, 2), Map.of(OATS, -4)))
			.isEqualTo(Map.of(OATS, 0, SOAP, 0));
	}

}
