package co.distrialdana.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Los festivos de Colombia, contra el calendario oficial de cada año (12-ux-ui/quote-deadlines.md#el-horario-laboral). */
class ColombianHolidaysTests {

	@Test
	void the2026HolidaysAreTheOfficialOnes() {
		assertThat(ColombianHolidays.of(2026)).containsExactlyInAnyOrder(
				LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-12"), LocalDate.parse("2026-03-23"),
				LocalDate.parse("2026-04-02"), LocalDate.parse("2026-04-03"), LocalDate.parse("2026-05-01"),
				LocalDate.parse("2026-05-18"), LocalDate.parse("2026-06-08"), LocalDate.parse("2026-06-15"),
				LocalDate.parse("2026-06-29"), LocalDate.parse("2026-07-20"), LocalDate.parse("2026-08-07"),
				LocalDate.parse("2026-08-17"), LocalDate.parse("2026-10-12"), LocalDate.parse("2026-11-02"),
				LocalDate.parse("2026-11-16"), LocalDate.parse("2026-12-08"), LocalDate.parse("2026-12-25"));
	}

	@Test
	void the2027HolidaysAreTheOfficialOnes() {
		assertThat(ColombianHolidays.of(2027)).containsExactlyInAnyOrder(
				LocalDate.parse("2027-01-01"), LocalDate.parse("2027-01-11"), LocalDate.parse("2027-03-22"),
				LocalDate.parse("2027-03-25"), LocalDate.parse("2027-03-26"), LocalDate.parse("2027-05-01"),
				LocalDate.parse("2027-05-10"), LocalDate.parse("2027-05-31"), LocalDate.parse("2027-06-07"),
				LocalDate.parse("2027-07-05"), LocalDate.parse("2027-07-20"), LocalDate.parse("2027-08-07"),
				LocalDate.parse("2027-08-16"), LocalDate.parse("2027-10-18"), LocalDate.parse("2027-11-01"),
				LocalDate.parse("2027-11-15"), LocalDate.parse("2027-12-08"), LocalDate.parse("2027-12-25"));
	}

	@Test
	void aDayIsAHolidayOrNot() {
		assertThat(ColombianHolidays.isHoliday(LocalDate.parse("2026-12-08"))).isTrue();
		assertThat(ColombianHolidays.isHoliday(LocalDate.parse("2026-12-09"))).isFalse();
		// El 6 de enero de 2026 cae martes: se corre al lunes 12
		assertThat(ColombianHolidays.isHoliday(LocalDate.parse("2026-01-06"))).isFalse();
	}

}
