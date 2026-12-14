package co.distrialdana.quotes.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import co.distrialdana.quotes.domain.CartRuleBroken.Rule;

class CartTests {

	private static final CartLimits LIMITS = new CartLimits(50, 3);

	private static final UUID OATS = UUID.randomUUID();

	private static final UUID SOAP = UUID.randomUUID();

	private static final UUID RICE = UUID.randomUUID();

	private static Cart cart(Map<UUID, Integer> items) {
		return new Cart(UUID.randomUUID(), null, items, 4);
	}

	private static Branch branch(Branch.Block block) {
		return new Branch(UUID.randomUUID(), 1, "Calle 1 # 2-3", "Neiva, Huila", Optional.ofNullable(block));
	}

	private static Rule broken(Runnable change) {
		return assertThatExceptionOfType(CartRuleBroken.class).isThrownBy(change::run).actual().rule();
	}

	@Test
	void theSamePresentationIsOneLineWithTheLastQuantity() {
		Cart cart = cart(Map.of());
		cart.put(OATS, 2, LIMITS);
		cart.put(OATS, 5, LIMITS);

		assertThat(cart.items()).isEqualTo(Map.of(OATS, 5));
	}

	@Test
	void theLimitsAreInclusive() {
		Cart cart = cart(Map.of());
		cart.put(OATS, 50, LIMITS);
		assertThat(broken(() -> cart.put(OATS, 51, LIMITS))).isEqualTo(Rule.BOX_LIMIT);
		cart.put(SOAP, 1, LIMITS);
		cart.put(RICE, 1, LIMITS);
		assertThat(broken(() -> cart.put(UUID.randomUUID(), 1, LIMITS))).isEqualTo(Rule.TOO_MANY_PRODUCTS);
		// Lleno, lo que ya está se puede cambiar
		cart.put(RICE, 2, LIMITS);
		assertThat(cart.items()).isEqualTo(Map.of(OATS, 50, SOAP, 1, RICE, 2));
	}

	@Test
	void onlyWhatIsInTheCartCanBeRemoved() {
		Cart cart = cart(Map.of(OATS, 2));
		assertThat(broken(() -> cart.remove(SOAP))).isEqualTo(Rule.NOT_IN_CART);
		cart.remove(OATS);
		assertThat(cart.isEmpty()).isTrue();
	}

	@Test
	void whatDoesNotFitIsAdjustedAndWhatRanOutKeepsItsBoxes() {
		Map<UUID, Integer> items = new HashMap<>(Map.of(OATS, 6, SOAP, 2, RICE, 3));
		Cart cart = cart(items);

		List<Adjustment> adjustments = cart.adjustTo(Map.of(OATS, 4, SOAP, 2, RICE, 0));

		assertThat(adjustments).containsExactlyInAnyOrder(new Adjustment(OATS, 6, 4), new Adjustment(RICE, 3, 0));
		assertThat(cart.items()).isEqualTo(Map.of(OATS, 4, SOAP, 2, RICE, 3));
	}

	@Test
	void theBranchIsTheChosenOneOrTheOnlyOneThatCanReserve() {
		Branch open = branch(null);
		Branch closed = branch(Branch.Block.DISABLED);
		Cart cart = cart(Map.of());

		assertThat(cart.branch(List.of(closed, open))).contains(open);
		assertThat(cart.branch(List.of(open, branch(null)))).isEmpty();
		assertThat(cart.branch(List.of(closed))).isEmpty();

		// La escogida se conserva aunque ya no pueda reservar, para poder decir por qué
		cart.choose(closed);
		assertThat(cart.branch(List.of(closed, open))).contains(closed);
		// Y si ya no es de la cuenta, es como si no hubiera escogido
		assertThat(cart.branch(List.of(open, branch(null)))).isEmpty();
	}

	@Test
	void eachLineSaysHowItIs() {
		assertThat(line(true, 2, 5).status(1)).isEqualTo(LineStatus.RESERVED);
		assertThat(line(true, 0, 5).status(1)).isEqualTo(LineStatus.NOT_RESERVED);
		assertThat(line(true, 0, 0).status(1)).isEqualTo(LineStatus.SOLD_OUT);
		assertThat(line(false, 2, 5).status(1)).isEqualTo(LineStatus.UNAVAILABLE);
		// Sin sucursal no se sabe si hay
		assertThat(line(true, 0, 0).status(null)).isEqualTo(LineStatus.NOT_RESERVED);
	}

	@Test
	void theMostThatFitsCountsWhatIsAlreadyReserved() {
		assertThat(line(true, 2, 10).maxBoxes(LIMITS)).isEqualTo(10);
		assertThat(line(true, 2, 80).maxBoxes(LIMITS)).isEqualTo(50);
		// El stock bajó por debajo de lo apartado: lo suyo se respeta
		assertThat(line(true, 6, 2).maxBoxes(LIMITS)).isEqualTo(6);
		assertThat(line(false, 6, 8).maxBoxes(LIMITS)).isZero();
	}

	private static StockLine line(boolean visible, int reserved, int available) {
		return new StockLine(OATS, "REF-0001", "galletas-de-avena", "Galletas de avena", "GALL X6", 12, null, visible,
				reserved, null, available);
	}

}
