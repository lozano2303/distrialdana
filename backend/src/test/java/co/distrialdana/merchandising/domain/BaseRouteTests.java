package co.distrialdana.merchandising.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import co.distrialdana.merchandising.domain.BaseRoute.Slot;
import co.distrialdana.merchandising.domain.RouteRuleBroken.Rule;

/** Los bloques de la ruta base y lo que no acepta (12-ux-ui/marketing-routes.md#reglas). */
class BaseRouteTests {

	private static final UUID SHOP = UUID.randomUUID();

	private static RouteItem visit(int week, int day, int position, int minutes) {
		return RouteItem.visit(new Slot(week, day), position, minutes, SHOP);
	}

	private static RouteItem lunch(int position) {
		return RouteItem.lunch(new Slot(1, 1), position, 120);
	}

	private static Rule broken(List<RouteItem> items) {
		try {
			new BaseRoute(items);
		}
		catch (RouteRuleBroken ex) {
			return ex.rule();
		}
		return null;
	}

	@Test
	void itKeepsTheItemsByWeekDayAndPosition() {
		BaseRoute route = new BaseRoute(
				List.of(visit(2, 1, 1, 60), visit(1, 3, 1, 60), visit(1, 1, 2, 30), visit(1, 1, 1, 60)));

		assertThat(route.items()).containsExactly(visit(1, 1, 1, 60), visit(1, 1, 2, 30), visit(1, 3, 1, 60),
				visit(2, 1, 1, 60));
		assertThat(route.days()).containsOnlyKeys(new Slot(1, 1), new Slot(1, 3), new Slot(2, 1));
		assertThat(route.visitsIn(1)).isEqualTo(3);
		assertThat(route.visitsIn(2)).isEqualTo(1);
		assertThat(route.customers()).containsExactly(SHOP);
	}

	@Test
	void onlyVisitsCountAsVisits() {
		BaseRoute route = new BaseRoute(
				List.of(visit(1, 1, 1, 60), lunch(2), RouteItem.task(new Slot(1, 1), 3, 30, "Inventario")));

		assertThat(route.visitsIn(1)).isEqualTo(1);
	}

	@Test
	void aDayHasOneLunchAtMost() {
		assertThat(broken(List.of(lunch(1), lunch(2)))).isEqualTo(Rule.TWO_LUNCHES);
	}

	@Test
	void positionsGoFromOneWithoutGapsOrRepeats() {
		assertThat(broken(List.of(visit(1, 1, 2, 60)))).isEqualTo(Rule.POSITIONS);
		assertThat(broken(List.of(visit(1, 1, 1, 60), visit(1, 1, 3, 60)))).isEqualTo(Rule.POSITIONS);
		assertThat(broken(List.of(visit(1, 1, 1, 60), visit(1, 1, 1, 60)))).isEqualTo(Rule.POSITIONS);
	}

	@Test
	void aDayLastsTwelveHoursAtMost() {
		List<RouteItem> twelveHours = new ArrayList<>(
				List.of(visit(1, 1, 1, 300), visit(1, 1, 2, 300), visit(1, 1, 3, 120)));
		assertThat(broken(twelveHours)).isNull();

		twelveHours.add(visit(1, 1, 4, 10));
		assertThat(broken(twelveHours)).isEqualTo(Rule.DAY_TOO_LONG);
	}

	@Test
	void anEmptyRouteIsValid() {
		assertThat(new BaseRoute(List.of()).days()).isEmpty();
	}

	@Test
	void anItemOutOfItsFormatDoesNotExist() {
		assertThatIllegalArgumentException().isThrownBy(() -> visit(1, 1, 1, 65));
		assertThatIllegalArgumentException().isThrownBy(() -> visit(1, 1, 1, 0));
		assertThatIllegalArgumentException().isThrownBy(() -> visit(1, 1, 1, 310));
		assertThatIllegalArgumentException().isThrownBy(() -> visit(3, 1, 1, 60));
		assertThatIllegalArgumentException().isThrownBy(() -> visit(1, 7, 1, 60));
		assertThatIllegalArgumentException().isThrownBy(() -> visit(1, 1, 31, 60));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RouteItem(new Slot(1, 1), 1, RouteItemType.VISIT, 60, null, null));
		assertThatIllegalArgumentException().isThrownBy(() -> RouteItem.task(new Slot(1, 1), 1, 30, " "));
		assertThatExceptionOfType(RouteRuleBroken.class).isThrownBy(() -> new BaseRoute(List.of(lunch(1), lunch(2))));
	}

}
