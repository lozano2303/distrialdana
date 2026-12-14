package co.distrialdana.realtime;

/**
 * Un destino al que la web se puede suscribir (07-api/realtime.md#destinos). Cada módulo registra los suyos como beans
 * del perfil {@code realtime} y decide quién puede; lo que nadie acepta, se niega.
 */
public interface RealtimeDestination {

	/**
	 * Si este destino existe y esa persona se puede suscribir. Se pregunta una vez, al suscribirse. El intermediario
	 * entiende comodines: un destino con ellos no se puede aceptar.
	 */
	boolean accepts(String destination, Subscriber subscriber);

}
