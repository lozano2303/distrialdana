package co.distrialdana.merchandising.application;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.merchandising.domain.BaseRoute;

/** Las rutas base guardadas: una por mercaderista. */
@SecondaryPort
public interface RouteStore {

	/**
	 * @param version 0 si nunca se ha guardado
	 * @param updatedAt null si nunca se ha guardado, como {@code updatedBy}
	 */
	record StoredRoute(BaseRoute route, int version, Instant updatedAt, UUID updatedBy) {

		public static final StoredRoute NEVER_SAVED = new StoredRoute(BaseRoute.EMPTY, 0, null, null);

	}

	StoredRoute find(UUID merchandiserId);

	/** Las de esas cuentas; las que nunca se han guardado no aparecen. */
	Map<UUID, BaseRoute> findAll(Collection<UUID> merchandiserIds);

	/** La ruta bloqueada hasta que termine la transacción: dos personas que guardan a la vez pasan una después de la otra. */
	StoredRoute lock(UUID merchandiserId);

	/** Reemplaza los bloques de una ruta bloqueada y sube la versión. */
	void save(UUID merchandiserId, BaseRoute route, UUID editorId, Instant now);

	/** De quiénes es la ruta guardada en que está cada cliente; los que no están en ninguna no aparecen. */
	Map<UUID, Set<UUID>> ownersByCustomer(Collection<UUID> customerIds);

}
