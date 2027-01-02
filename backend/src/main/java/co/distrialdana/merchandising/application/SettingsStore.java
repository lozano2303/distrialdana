package co.distrialdana.merchandising.application;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.merchandising.domain.MerchandisingSettings;

/** La configuración guardada: una sola para todos. */
@SecondaryPort
public interface SettingsStore {

	record StoredSettings(MerchandisingSettings settings, int version) {
	}

	StoredSettings get();

	/** La configuración bloqueada hasta que termine la transacción. */
	StoredSettings lock();

	/** Guarda la configuración bloqueada, sube la versión y deja el cambio en la auditoría. */
	void save(MerchandisingSettings before, MerchandisingSettings after, UUID adminId, InetAddress ip, Instant now);

}
