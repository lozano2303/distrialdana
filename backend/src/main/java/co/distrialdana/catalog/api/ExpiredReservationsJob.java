package co.distrialdana.catalog.api;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import co.distrialdana.catalog.application.CartReservations;

/** En el worker: cada minuto borra las reservas de carrito que vencieron (RNF-CON-02). */
@Component
@Profile("worker")
class ExpiredReservationsJob {

	private final CartReservations reservations;

	ExpiredReservationsJob(CartReservations reservations) {
		this.reservations = reservations;
	}

	@Scheduled(fixedDelayString = "${distrialdana.cart.expire-every:1m}", initialDelayString = "15s")
	void run() {
		while (reservations.deleteExpired() > 0) {
			// Sigue hasta que no quede ninguna
		}
	}

}
