package co.distrialdana.realtime;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** Un cliente STOMP real contra el proceso de tiempo real, para las pruebas. */
public final class StompTestClient implements AutoCloseable {

	private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());

	private final int port;

	public StompTestClient(int port) {
		this.port = port;
		client.setMessageConverter(new JacksonJsonMessageConverter());
	}

	/** Sin token (null), se conecta sin el encabezado. */
	public StompSession connect(String token) throws Exception {
		StompHeaders connect = new StompHeaders();
		if (token != null) {
			connect.add("Authorization", "Bearer " + token);
		}
		return client
			.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connect,
					new StompSessionHandlerAdapter() {
					})
			.get(5, TimeUnit.SECONDS);
	}

	/** Lo que llegue a ese destino, en orden. */
	public static BlockingQueue<Map<String, Object>> subscribe(StompSession session, String destination) {
		BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
		session.subscribe(destination, into(received));
		return received;
	}

	public static StompFrameHandler into(BlockingQueue<Map<String, Object>> received) {
		return new StompFrameHandler() {

			@Override
			public Type getPayloadType(StompHeaders headers) {
				return Map.class;
			}

			@Override
			@SuppressWarnings("unchecked")
			public void handleFrame(StompHeaders headers, Object payload) {
				received.add((Map<String, Object>) payload);
			}

		};
	}

	/** Espera a que el servidor tenga las suscripciones: un recibo de STOMP no llega con el intermediario simple. */
	public static void settle() throws InterruptedException {
		Thread.sleep(300);
	}

	@Override
	public void close() {
		client.stop();
	}

}
