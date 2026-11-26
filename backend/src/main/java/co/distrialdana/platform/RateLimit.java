package co.distrialdana.platform;

import java.time.Duration;

/**
 * Un límite de peticiones: cuántas caben en un periodo para una misma llave (una IP, un correo). El nombre separa
 * los contadores de cada límite (07-api/guidelines.md, Límites).
 */
public record RateLimit(String name, long capacity, Duration period) {

	/** Peticiones en general a la API, por IP. */
	public static final RateLimit API_PER_IP = new RateLimit("api-ip", 300, Duration.ofMinutes(1));

}
