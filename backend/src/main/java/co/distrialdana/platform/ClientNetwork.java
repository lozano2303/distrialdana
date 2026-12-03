package co.distrialdana.platform;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;

/**
 * La red desde la que llega una petición, para los límites (hallazgo S-09, 07-api/guidelines.md, Límites). Con IPv4 es
 * la dirección. Con IPv6 es su /64: un proveedor le da a cada conexión un /64 entero, y contar por dirección dejaría
 * que una sola máquina cambie de dirección y tenga un límite nuevo cada vez.
 * <p>
 * Sale en notación CIDR ({@code 203.0.113.7/32}, {@code 2001:db8:1:2:0:0:0:0/64}), que sirve igual como llave del
 * limitador en memoria y como {@code cidr} en PostgreSQL.
 */
public final class ClientNetwork {

	private static final int IPV6_PREFIX_BYTES = 8;

	private ClientNetwork() {
	}

	/**
	 * La red de una dirección escrita como texto, la de {@code getRemoteAddr()}. Si no es una IP, la devuelve igual:
	 * el limitador la cuenta como una llave más y la petición no se cae por eso.
	 */
	public static String of(String address) {
		if (address == null || address.isBlank()) {
			return address;
		}
		InetAddress ip;
		try {
			ip = InetAddress.ofLiteral(address.strip());
		}
		catch (IllegalArgumentException ex) {
			return address;
		}
		return of(ip);
	}

	public static String of(InetAddress address) {
		if (address instanceof Inet6Address) {
			byte[] network = Arrays.copyOf(address.getAddress(), 16);
			Arrays.fill(network, IPV6_PREFIX_BYTES, network.length, (byte) 0);
			try {
				return InetAddress.getByAddress(network).getHostAddress() + "/64";
			}
			catch (java.net.UnknownHostException ex) {
				throw new IllegalStateException(ex);
			}
		}
		// IPv4, también la que llega como ::ffff:a.b.c.d (Java ya la entrega como IPv4)
		return address.getHostAddress() + "/32";
	}

}
