package co.distrialdana.merchandising.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Los mercaderistas: las cuentas internas activas con ese rol. */
@SecondaryPort
public interface Merchandisers {

	/**
	 * @param name su correo si todavía no tiene perfil
	 * @param agencyId null si no tiene agencia
	 */
	record Merchandiser(UUID userId, String name, Integer agencyId) {
	}

	/** Todos, por nombre. */
	List<Merchandiser> active();

	/** Vacío si la cuenta no existe o ya no es un mercaderista activo. */
	Optional<Merchandiser> find(UUID userId);

	/** El nombre de quien hizo un cambio, aunque su cuenta ya no esté activa. */
	Optional<String> nameOf(UUID userId);

}
