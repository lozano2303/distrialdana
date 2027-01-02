package co.distrialdana.merchandising.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import co.distrialdana.merchandising.domain.BaseRoute.Slot;
import co.distrialdana.merchandising.domain.RouteDay.TimedItem;

/** Las horas y los avisos de un día (12-ux-ui/marketing-routes.md#avisos-del-día). Jornada de 7:30 a 16:30 y 7 h de visita. */
class RouteDayTests {

	private static final Slot MONDAY = new Slot(1, 1);

	private static final Workday WORKDAY = new Workday(1, LocalTime.of(7, 30), LocalTime.of(16, 30), 420);

	private static final UUID SHOP = UUID.randomUUID();

	private static RouteDay day(Set<UUID> unavailable, RouteItem... items) {
		return RouteDay.of(List.of(items), WORKDAY, unavailable);
	}

	private static RouteItem visit(int position, int minutes) {
		return RouteItem.visit(MONDAY, position, minutes, SHOP);
	}

	@Test
	void eachItemStartsWhereThePreviousOneEnds() {
		RouteDay day = day(Set.of(), visit(1, 240), RouteItem.lunch(MONDAY, 2, 120), visit(3, 180));

		assertThat(day.items()).extracting(TimedItem::startsAt)
			.containsExactly(LocalTime.of(7, 30), LocalTime.of(11, 30), LocalTime.of(13, 30));
		assertThat(day.endsAt()).isEqualTo(LocalTime.of(16, 30));
		assertThat(day.visitMinutes()).isEqualTo(420);
		assertThat(day.warnings()).isEmpty();
	}

	@Test
	void tasksCountForTheTargetAndBreaksDoNot() {
		RouteDay day = day(Set.of(), visit(1, 60), RouteItem.task(MONDAY, 2, 30, "Inventario"),
				RouteItem.pause(MONDAY, 3, 30));

		assertThat(day.visitMinutes()).isEqualTo(90);
		assertThat(day.endsAt()).isEqualTo(LocalTime.of(9, 30));
	}

	@Test
	void itWarnsWhenTheDayIsLongerThanTheWorkday() {
		RouteDay day = day(Set.of(), visit(1, 300), RouteItem.lunch(MONDAY, 2, 120), visit(3, 160));

		assertThat(day.endsAt()).isEqualTo(LocalTime.of(17, 10));
		assertThat(day.warnings()).containsExactly(RouteWarning.minutes(RouteWarning.Code.OVER_WORKDAY, 40),
				RouteWarning.minutes(RouteWarning.Code.OVER_TARGET, 40));
	}

	@Test
	void itWarnsWhenTimeIsMissingAndThereIsNoLunch() {
		assertThat(day(Set.of(), visit(1, 300)).warnings()).containsExactly(
				RouteWarning.minutes(RouteWarning.Code.UNDER_TARGET, 120),
				new RouteWarning(RouteWarning.Code.NO_LUNCH, null, null));
	}

	@Test
	void itCountsEachUnavailableCustomerOnce() {
		RouteDay day = day(Set.of(SHOP), visit(1, 240), RouteItem.lunch(MONDAY, 2, 120), visit(3, 180));

		assertThat(day.warnings()).containsExactly(RouteWarning.count(RouteWarning.Code.INACTIVE_CUSTOMERS, 1));
	}

}
