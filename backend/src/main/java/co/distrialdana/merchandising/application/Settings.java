package co.distrialdana.merchandising.application;

import java.net.InetAddress;
import java.time.Clock;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.merchandising.application.SettingsStore.StoredSettings;
import co.distrialdana.merchandising.domain.MerchandisingSettings;

/** La configuración de mercadeo (12-ux-ui/marketing-routes.md#m5-la-configuración). */
@Service
@PrimaryPort
public class Settings {

	private final SettingsStore store;

	private final Clock clock;

	Settings(SettingsStore store, Clock clock) {
		this.store = store;
		this.clock = clock;
	}

	public record TaggedSettings(MerchandisingSettings settings, String tag) {

		static TaggedSettings of(StoredSettings stored) {
			return new TaggedSettings(stored.settings(), Versions.tag(stored.version()));
		}

	}

	@Transactional(readOnly = true)
	public TaggedSettings get() {
		return TaggedSettings.of(store.get());
	}

	/** Cambia el calendario de todos. Si no cambia nada, no sube la versión ni deja auditoría. */
	@Transactional
	public TaggedSettings change(MerchandisingSettings wanted, String ifMatch, UUID adminId, InetAddress ip) {
		StoredSettings current = store.lock();
		Versions.require(ifMatch, current.version(), "La configuración");
		if (!wanted.equals(current.settings())) {
			store.save(current.settings(), wanted, adminId, ip, clock.instant());
		}
		return TaggedSettings.of(store.get());
	}

}
