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

import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.security.AccessTokenVerifier;
import co.distrialdana.security.AccessTokenVerifier.VerifiedToken;

/**
 * Revisa cada mensaje que entra por la conexión, antes de que llegue al intermediario (07-api/realtime.md):
 * <ul>
 * <li>{@code CONNECT}: el token de acceso en {@code Authorization: Bearer …}. Sin él, la conexión se cierra.</li>
 * <li>{@code SUBSCRIBE}: solo a los destinos que ya existen. Los demás se niegan y se avisa por
 * {@code /user/queue/errors}.</li>
 * <li>{@code SEND}: nunca. Se escribe por REST.</li>
 * </ul>
 * No usa la protección CSRF de Spring para STOMP: el token va en un encabezado, que otro sitio no puede poner.
 */
class StompAuthInterceptor implements ChannelInterceptor {

	static final Set<String> ALLOWED = Set.of("/user/queue/notifications", "/user/queue/errors");

	private static final String BEARER = "Bearer ";

	private final AccessTokenVerifier verifier;

	private final RealtimeSessions sessions;

	private final ObjectProvider<RealtimeMessenger> messenger;

	StompAuthInterceptor(AccessTokenVerifier verifier, RealtimeSessions sessions,
			ObjectProvider<RealtimeMessenger> messenger) {
		this.verifier = verifier;
		this.sessions = sessions;
		this.messenger = messenger;
	}

	/** La persona de la conexión: su nombre es el {@code app_user_id}, que es a quien van los destinos /user. */
	record UserPrincipal(String name) implements Principal {

		@Override
		public String getName() {
			return name;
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
			accessor.setUser(new UserPrincipal(token.userId().toString()));
			sessions.authenticated(accessor.getSessionId(), token.sessionId(), token.expiresAt());
			return message;
		}
		if (command == StompCommand.SUBSCRIBE && !ALLOWED.contains(accessor.getDestination())) {
			error(accessor, "subscription_denied", "No puedes suscribirte a ese destino.");
			return null;
		}
		if (command == StompCommand.SEND) {
			error(accessor, "send_not_allowed", "Por aquí solo se reciben mensajes; se escribe por la API.");
			return null;
		}
		return message;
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
