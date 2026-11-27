package co.distrialdana.realtime;

import java.util.Map;

/**
 * Qué hacer con un tipo de aviso cuando llega al proceso de tiempo real. Cada módulo registra las suyas como beans del
 * perfil {@code realtime}; así el listener no cambia cuando llegan tipos nuevos.
 */
public interface RealtimeRoute {

	/** El tipo que atiende, por ejemplo {@code notification_created}. */
	String type();

	/**
	 * Arma el mensaje y lo envía con {@code messenger}.
	 * @param ids los identificadores que vinieron en el aviso, sin el tipo
	 */
	void deliver(Map<String, String> ids, RealtimeMessenger messenger);

}
