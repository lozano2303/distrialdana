package co.distrialdana.realtime;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Avisa al proceso de tiempo real que algo cambió (ADR-016): un {@code NOTIFY} en el canal {@code realtime}. Cualquier
 * proceso lo puede hacer: la API o el worker.
 * <p>
 * Va dentro de la transacción del cambio, y PostgreSQL solo lo entrega si esa transacción se confirma. El mensaje lleva
 * el tipo y los identificadores, nunca datos personales ni tokens: el tiempo real busca lo demás.
 */
@Service
public class RealtimeSignals {

	public static final String CHANNEL = "realtime";

	/** PostgreSQL acepta hasta 8000 bytes por aviso; los nuestros son mucho más cortos. */
	private static final int MAX_PAYLOAD = 7900;

	private final JdbcTemplate jdbc;

	private final JsonMapper json;

	RealtimeSignals(JdbcTemplate jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/**
	 * @param type el tipo del mensaje, por ejemplo {@code notification_created}
	 * @param ids los identificadores que necesita quien lo entrega, por ejemplo {@code userId}
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void notify(String type, Map<String, String> ids) {
		Map<String, String> message = new LinkedHashMap<>();
		message.put("type", type);
		message.putAll(ids);
		String payload = json.writeValueAsString(message);
		if (payload.length() > MAX_PAYLOAD) {
			throw new IllegalArgumentException("El aviso de tiempo real es demasiado largo: " + type);
		}
		jdbc.query("select pg_notify(?, ?)", rs -> null, CHANNEL, payload);
	}

}
