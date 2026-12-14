package co.distrialdana.realtime;

/** Si alguien está escuchando un destino. Sin nadie, no hace falta armar el mensaje. */
public interface RealtimeAudience {

	boolean isWatched(String destination);

}
