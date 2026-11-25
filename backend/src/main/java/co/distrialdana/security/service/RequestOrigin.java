package co.distrialdana.security.service;

import java.net.InetAddress;

/** Desde dónde llegó la petición: queda como evidencia en los códigos, sesiones y aceptaciones. */
public record RequestOrigin(InetAddress ipAddress, String userAgent) {

	private static final int MAX_USER_AGENT = 255;

	public RequestOrigin {
		if (userAgent != null && userAgent.length() > MAX_USER_AGENT) {
			userAgent = userAgent.substring(0, MAX_USER_AGENT);
		}
	}

}
