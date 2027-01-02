package co.distrialdana.merchandising.domain;

/** Qué se hace con la ruta de un festivo (12-ux-ui/marketing-routes.md#los-festivos). */
public enum HolidayPolicy {

	/** Pasa al siguiente día hábil de esa semana y corre las demás; la desplazada no se hace. */
	MOVE,
	/** Se trabaja normal. */
	KEEP,
	/** No se hace. */
	CANCEL

}
