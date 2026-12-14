package co.distrialdana.realtime.web;

import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

import co.distrialdana.realtime.RealtimeDestination;
import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.security.AccessTokenVerifier;

/**
 * El proceso de tiempo real (ADR-010): WebSocket con STOMP en {@code /ws}, sin SockJS, con el intermediario simple en
 * memoria y latidos cada 10 segundos en los dos sentidos.
 */
@Configuration(proxyBeanMethods = false)
@Profile("realtime")
@EnableWebSocketMessageBroker
final class WebSocketConfiguration implements WebSocketMessageBrokerConfigurer {

	static final long HEARTBEAT_MILLIS = 10_000;

	private final StompAuthInterceptor auth;

	private final RealtimeSessions sessions;

	private final ThreadPoolTaskScheduler scheduler;

	private final String[] allowedOrigins;

	WebSocketConfiguration(AccessTokenVerifier verifier, ObjectProvider<RealtimeDestination> destinations,
			ObjectProvider<RealtimeMessenger> messenger, Clock clock,
			@Value("${distrialdana.realtime.max-subscriptions}") int maxSubscriptions,
			@Value("${distrialdana.realtime.allowed-origins}") String[] allowedOrigins) {
		this.sessions = new RealtimeSessions(clock, maxSubscriptions);
		this.auth = new StompAuthInterceptor(verifier, sessions, destinations, messenger);
		this.allowedOrigins = allowedOrigins.clone();
		this.scheduler = new ThreadPoolTaskScheduler();
		this.scheduler.setPoolSize(2);
		this.scheduler.setThreadNamePrefix("realtime-");
		this.scheduler.initialize();
		this.scheduler.scheduleAtFixedRate(sessions::closeExpired, RealtimeSessions.SWEEP_EVERY);
	}

	@Bean
	RealtimeSessions realtimeSessions() {
		return sessions;
	}

	@Bean(destroyMethod = "shutdown")
	ThreadPoolTaskScheduler realtimeTaskScheduler() {
		return scheduler;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		registry.addEndpoint("/ws").setAllowedOriginPatterns(allowedOrigins);
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker("/topic", "/queue")
			.setHeartbeatValue(new long[] { HEARTBEAT_MILLIS, HEARTBEAT_MILLIS })
			.setTaskScheduler(scheduler);
		// Nada llega a la aplicación por STOMP: se escribe por REST
		registry.setApplicationDestinationPrefixes("/app");
		registry.setUserDestinationPrefix("/user");
		// Dos cambios seguidos de las mismas cajas llegan en ese orden: el último número es el que queda
		registry.setPreservePublishOrder(true);
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(auth);
	}

	@Override
	public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
		registration.addDecoratorFactory(sessions);
	}

}
