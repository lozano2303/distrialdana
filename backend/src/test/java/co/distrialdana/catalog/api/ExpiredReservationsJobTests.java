package co.distrialdana.catalog.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.catalog.application.CartReservations;
import co.distrialdana.security.SecurityTestSupport;

/** RNF-CON-02: el worker borra lo vencido y no toca lo vigente ni lo que está en revisión. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class ExpiredReservationsJobTests {

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private MutableClock clock;

	@Autowired
	private CartReservations reservations;

	private UUID presentationId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		String tag = UUID.randomUUID().toString();
		presentationId = jdbc.queryForObject("""
				with l as (select min(product_line_id) as id from catalog.product_line),
				c as (insert into catalog.category (product_line_id, name) select id, ? from l returning category_id),
				s as (insert into catalog.segment (category_id, name) select category_id, ? from c returning segment_id),
				a as (insert into catalog.partner (product_line_id, name) select id, ? from l returning partner_id),
				b as (insert into catalog.brand (partner_id, name) select partner_id, ? from a returning brand_id),
				p as (insert into catalog.product (brand_id, segment_id, commercial_name, slug)
				      select brand_id, segment_id, 'Galletas de Ejemplo', ? from b, s returning product_id)
				insert into catalog.presentation (product_id, reference, short_name, units_per_box)
				select product_id, ?, 'GALL X6', 12 from p returning presentation_id""", UUID.class, tag, tag, tag, tag,
				"p-" + tag, "R-" + tag.substring(0, 8));
		jdbc.update("""
				insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock) values (?, 1, 10)""",
				presentationId);
	}

	/** Sin segundos, está en revisión: no vence con el reloj del carrito. */
	private long reserve(Integer secondsLeft) {
		return jdbc.queryForObject("""
				insert into catalog.stock_reservation (presentation_id, agency_id, status, cart_id, quote_id, app_user_id,
				  boxes, expires_at, in_review_since)
				select presentation_id, agency_id, cast(? as catalog.reservation_status_enum), ?, ?, ?, 1, ?, ?
				from catalog.presentation_stock where presentation_id = ? order by agency_id limit 1
				returning stock_reservation_id""", Long.class, secondsLeft == null ? "in_review" : "in_cart",
				secondsLeft == null ? null : UUID.randomUUID(), secondsLeft == null ? UUID.randomUUID() : null,
				UUID.randomUUID(),
				secondsLeft == null ? null : Timestamp.from(clock.instant().plusSeconds(secondsLeft)),
				secondsLeft == null ? Timestamp.from(clock.instant()) : null, presentationId);
	}

	private boolean exists(long reservation) {
		return jdbc.queryForObject("select count(*) from catalog.stock_reservation where stock_reservation_id = ?",
				Integer.class, reservation) == 1;
	}

	private void run() {
		new ExpiredReservationsJob(reservations).run();
	}

	@Test
	void deletesOnlyWhatExpired() {
		long expired = reserve(-1);
		long live = reserve(60);
		long inReview = reserve(null);

		run();

		assertThat(exists(expired)).isFalse();
		assertThat(exists(live)).isTrue();
		assertThat(exists(inReview)).isTrue();
	}

	/** Si un cliente está renovando justo esa reserva, el worker no lo espera: la deja para la próxima vuelta. */
	@Test
	void skipsWhatAnotherTransactionIsChanging() throws Exception {
		long busy = reserve(-1);
		try (Connection connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try (PreparedStatement lock = connection
				.prepareStatement("select 1 from catalog.stock_reservation where stock_reservation_id = ? for update")) {
				lock.setObject(1, busy);
				lock.execute();
				run();
				assertThat(exists(busy)).isTrue();
			}
			finally {
				connection.rollback();
			}
		}
		run();
		assertThat(exists(busy)).isFalse();
	}

}
