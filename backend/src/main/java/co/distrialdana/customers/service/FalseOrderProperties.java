package co.distrialdana.customers.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Con cuántas posibles órdenes falsas, y en cuánto tiempo, se suspenden las reservas (Q-018, por confirmar).
 * Cambiarlos no suspende ni levanta a nadie: rigen desde la siguiente incidencia.
 */
@ConfigurationProperties("distrialdana.customers.false-orders")
record FalseOrderProperties(int limit, Duration window) {

	FalseOrderProperties {
		if (limit < 1 || window == null || window.toDays() < 1) {
			throw new IllegalArgumentException("distrialdana.customers.false-orders: limit desde 1 y window desde 1d");
		}
	}

}
