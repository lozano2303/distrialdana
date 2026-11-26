package co.distrialdana.security.service;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.Locale;

/**
 * Resúmenes para que una persona reconozca sus sesiones sin exponer datos de más: el navegador y el sistema en vez
 * del User-Agent completo, y la IP con el último bloque oculto.
 */
final class Devices {

	private static final String UNKNOWN = "Dispositivo desconocido";

	private Devices() {
	}

	/** Por ejemplo "Chrome en Windows" o "App de campo en Android". */
	static String describe(String userAgent) {
		if (userAgent == null || userAgent.isBlank()) {
			return UNKNOWN;
		}
		String ua = userAgent.toLowerCase(Locale.ROOT);
		String client = client(ua);
		String system = system(ua);
		if (client == null && system == null) {
			return UNKNOWN;
		}
		if (client == null) {
			return "Navegador en " + system;
		}
		return system == null ? client : client + " en " + system;
	}

	private static String client(String ua) {
		if (ua.contains("expo") || ua.contains("okhttp") || ua.contains("distrialdana")) {
			return "App de campo";
		}
		if (ua.contains("edg/")) {
			return "Edge";
		}
		if (ua.contains("opr/")) {
			return "Opera";
		}
		if (ua.contains("firefox/")) {
			return "Firefox";
		}
		if (ua.contains("chrome/") || ua.contains("crios/")) {
			return "Chrome";
		}
		if (ua.contains("safari/")) {
			return "Safari";
		}
		return null;
	}

	private static String system(String ua) {
		if (ua.contains("android")) {
			return "Android";
		}
		if (ua.contains("iphone") || ua.contains("ipad")) {
			return "iPhone";
		}
		if (ua.contains("windows")) {
			return "Windows";
		}
		if (ua.contains("mac os")) {
			return "Mac";
		}
		if (ua.contains("linux")) {
			return "Linux";
		}
		return null;
	}

	/** IPv4 sin el último número ({@code 190.25.10.x}); IPv6 solo con sus tres primeros grupos. */
	static String approximateIp(InetAddress ip) {
		if (ip == null) {
			return null;
		}
		if (ip.isLoopbackAddress()) {
			return "local";
		}
		String address = ip.getHostAddress();
		if (ip instanceof Inet4Address) {
			return address.substring(0, address.lastIndexOf('.')) + ".x";
		}
		String[] groups = address.split(":");
		return groups.length < 3 ? "::x" : groups[0] + ":" + groups[1] + ":" + groups[2] + ":x";
	}

}
