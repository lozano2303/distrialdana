package co.distrialdana.realtime.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;
import tools.jackson.databind.json.JsonMapper;

/** Cada aviso va a la ruta de su tipo, y lo que no se entiende se ignora sin tumbar el listener. */
class RealtimeDispatcherTests {

	private final List<Map<String, String>> delivered = new CopyOnWriteArrayList<>();

	private final RealtimeRoute route = new RealtimeRoute() {

		@Override
		public String type() {
			return "notification_created";
		}

		@Override
		public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
			if (ids.containsKey("boom")) {
				throw new IllegalStateException("falló la ruta");
			}
			delivered.add(ids);
		}

	};

	private final RealtimeDispatcher dispatcher = new RealtimeDispatcher(List.of(route), mock(RealtimeMessenger.class),
			JsonMapper.builder().build());

	@Test
	void eachMessageGoesToItsRouteWithoutTheType() {
		dispatcher.dispatch("{\"type\":\"notification_created\",\"userId\":\"u1\",\"notificationId\":\"n1\"}");

		assertThat(delivered).containsExactly(Map.of("userId", "u1", "notificationId", "n1"));
	}

	@Test
	void whatCannotBeDeliveredIsIgnored() {
		dispatcher.dispatch("esto no es JSON");
		dispatcher.dispatch("{\"userId\":\"u1\"}");
		dispatcher.dispatch("{\"type\":\"quote_message_created\",\"quoteId\":\"q1\"}");
		dispatcher.dispatch("{\"type\":\"notification_created\",\"boom\":\"sí\"}");

		assertThat(delivered).isEmpty();
		// Y el siguiente sigue llegando
		dispatcher.dispatch("{\"type\":\"notification_created\",\"userId\":\"u2\"}");
		assertThat(delivered).hasSize(1);
	}

}
