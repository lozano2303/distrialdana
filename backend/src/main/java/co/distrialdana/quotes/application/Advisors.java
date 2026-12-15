package co.distrialdana.quotes.application;

import java.util.OptionalInt;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Lo que este módulo sabe de los asesores, que son de security y locations. */
@SecondaryPort
public interface Advisors {

	/** La agencia asignada; vacía si no tiene, y entonces atiende todas (Q-054). */
	OptionalInt agencyOf(UUID userId);

	/** Solo el nombre, sin apellido; vacío si no tiene perfil. */
	String firstName(UUID userId);

}
