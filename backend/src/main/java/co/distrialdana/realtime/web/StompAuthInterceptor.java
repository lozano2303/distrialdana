package co.distrialdana.realtime.web;

import java.security.Principal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;

import co.distrialdana.realtime.RealtimeDestination;
import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.Subscriber;
import co.distrialdana.security.AccessTokenVerifier;
import co.distrialdana.security.AccessTokenVerifier.VerifiedToken;

/**
 * Revisa cada mensaje que entra por la conexión, antes de que llegue al intermediario (07-api/realtime.md):
 * <ul>
 * <li>{@code CONNECT}: el token de acceso en {@code Authorization: Bearer …}. Sin él, la conexión se cierra.</li>
 * <li>{@code SUBSCRIBE}: solo a los destinos que un módulo acepta para esa persona, y hasta el tope por conexión. Los demás
 * se niegan y se avisa por {@code /user/queue/errors}.</li>
 * <li>{@code SEND}: nunca. Se escribe por REST.</li>
 * </ul>
 * No usa la protección CSRF de Spring para STOMP: el token va en un encabezado, que otro sitio no puede poner.
 */
class StompAuthInterceptor implements ChannelInterceptor {

	/** Los de este proceso y los avisos; los demás los registra cada módulo. */
	private static final Set<String> OWN = Set.of("/user/queue/notifications", "/user/queue/errors");

	private static final String BEARER = "Bearer ";

	private static final String DENIED = "subscription_denied";

	private final AccessTokenVerifier verifier;

	private final RealtimeSessions sessions;

	private final ObjectProvider<RealtimeDestination> destinations;

	private final ObjectProvider<RealtimeMessenger> messenger;

	StompAuthInterceptor(AccessTokenVerifier verifier, RealtimeSessions sessions,
			ObjectProvider<RealtimeDestination> destinations, ObjectProvider<RealtimeMessenger> messenger) {
		this.verifier = verifier;
		this.sessions = sessions;
		this.destinations = destinations;
		this.messenger = messenger;
	}

	/** La persona de la conexión: su nombre es el {@code app_user_id}, que es a quien van los destinos /user. */
	record UserPrincipal(Subscriber subscriber) implements Principal {

		@Override
		public String getName() {
			return subscriber.userId().toString();
		}

	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (accessor == null || accessor.getCommand() == null) {
			return message;
		}
		StompCommand command = accessor.getCommand();
		if (command == StompCommand.CONNECT) {
			VerifiedToken token = verifier.verify(bearer(accessor.getFirstNativeHeader("Authorization")))
				.orElseThrow(() -> new MessageDeliveryException("Falta el token de acceso, no es válido o ya venció."));
			accessor.setUser(new UserPrincipal(new Subscriber(token.userId(), token.roles())));
			sessions.authenticated(accessor.getSessionId(), token.sessionId(), token.expiresAt());
			return message;
		}
		if (command == StompCommand.SUBSCRIBE) {
			return subscribe(accessor) ? message : null;
		}
		if (command == StompCommand.UNSUBSCRIBE) {
			sessions.unsubscribed(accessor.getSessionId(), accessor.getSubscriptionId());
			return message;
		}
		if (command == StompCommand.SEND) {
			error(accessor, "send_not_allowed", "Por aquí solo se reciben mensajes; se escribe por la API.");
			return null;
		}
		return message;
	}

	private boolean subscribe(StompHeaderAccessor accessor) {
		String destination = accessor.getDestination();
		if (!(accessor.getUser() instanceof UserPrincipal user) || destination == null
				|| accessor.getSubscriptionId() == null) {
			return false;
		}
		if (!sessions.hasRoom(accessor.getSessionId())) {
			error(accessor, DENIED, "Esta conexión llegó al máximo de suscripciones.");
			return false;
		}
		if (!OWN.contains(destination)
				&& destinations.stream().noneMatch(known -> known.accepts(destination, user.subscriber()))) {
			error(accessor, DENIED, "No puedes suscribirte a ese destino.");
			return false;
		}
		sessions.subscribed(accessor.getSessionId(), accessor.getSubscriptionId(), destination);
		return true;
	}

	private void error(StompHeaderAccessor accessor, String type, String detail) {
		Principal user = accessor.getUser();
		if (user == null) {
			return;
		}
		String destination = accessor.getDestination();
		messenger.getObject()
			.toUser(UUID.fromString(user.getName()), "/queue/errors", type,
					Map.of("destination", destination == null ? "" : destination, "detail", detail));
	}

	private static String bearer(String header) {
		return header != null && header.startsWith(BEARER) ? header.substring(BEARER.length()).strip() : null;
	}

}
