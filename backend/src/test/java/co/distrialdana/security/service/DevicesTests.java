package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;

import org.junit.jupiter.api.Test;

class DevicesTests {

	@Test
	void commonBrowsersAndSystems() {
		assertThat(Devices.describe(
				"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"))
			.isEqualTo("Chrome en Windows");
		assertThat(Devices.describe(
				"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36 Edg/131.0"))
			.isEqualTo("Edge en Windows");
		assertThat(Devices.describe("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Safari/604.1"))
			.isEqualTo("Safari en iPhone");
		assertThat(Devices.describe("Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0"))
			.isEqualTo("Firefox en Linux");
		assertThat(Devices.describe("okhttp/4.12.0 (Linux; Android 14)")).isEqualTo("App de campo en Android");
	}

	@Test
	void unknownAgents() {
		assertThat(Devices.describe(null)).isEqualTo("Dispositivo desconocido");
		assertThat(Devices.describe("curl/8.5.0")).isEqualTo("Dispositivo desconocido");
		assertThat(Devices.describe("algo (Windows)")).isEqualTo("Navegador en Windows");
		assertThat(Devices.describe("Opera OPR/115.0")).isEqualTo("Opera");
	}

	@Test
	void theLastBlockOfTheIpIsHidden() {
		assertThat(Devices.approximateIp(InetAddress.ofLiteral("190.25.10.44"))).isEqualTo("190.25.10.x");
		assertThat(Devices.approximateIp(InetAddress.ofLiteral("2001:db8:85a3::8a2e:370:7334"))).isEqualTo("2001:db8:85a3:x");
		assertThat(Devices.approximateIp(InetAddress.ofLiteral("::1"))).isEqualTo("local");
		assertThat(Devices.approximateIp(null)).isNull();
	}

}
