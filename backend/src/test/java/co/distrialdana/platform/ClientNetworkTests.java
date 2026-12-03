package co.distrialdana.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;

import org.junit.jupiter.api.Test;

/** Hallazgo S-09: con IPv6, una sola conexión tiene todo un /64; los límites cuentan la red, no la dirección. */
class ClientNetworkTests {

	@Test
	void anIpv4AddressIsItsOwnNetwork() {
		assertThat(ClientNetwork.of("203.0.113.7")).isEqualTo("203.0.113.7/32");
		assertThat(ClientNetwork.of("203.0.113.8")).isNotEqualTo(ClientNetwork.of("203.0.113.7"));
	}

	@Test
	void ipv6AddressesInTheSameSlash64AreOneNetwork() {
		String first = ClientNetwork.of("2001:db8:1:2::1");
		assertThat(first).isEqualTo("2001:db8:1:2:0:0:0:0/64");
		assertThat(ClientNetwork.of("2001:db8:1:2:ffff:ffff:ffff:ffff")).isEqualTo(first);
		assertThat(ClientNetwork.of("2001:db8:1:3::1")).isNotEqualTo(first);
	}

	@Test
	void anIpv4MappedAddressCountsAsIpv4() {
		assertThat(ClientNetwork.of("::ffff:203.0.113.7")).isEqualTo("203.0.113.7/32");
	}

	@Test
	void theSameNetworkFromAnInetAddress() {
		assertThat(ClientNetwork.of(InetAddress.ofLiteral("2001:db8:1:2::abcd"))).isEqualTo("2001:db8:1:2:0:0:0:0/64");
	}

	@Test
	void somethingThatIsNotAnIpStaysAsItCame() {
		assertThat(ClientNetwork.of("no-es-una-ip")).isEqualTo("no-es-una-ip");
		assertThat(ClientNetwork.of((String) null)).isNull();
	}

}
