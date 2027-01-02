package co.distrialdana.merchandising.domain;

/**
 * Algo que el coordinador debe mirar en un día. Avisa, pero no impide guardar.
 *
 * @param minutes en los avisos de tiempo; null en los demás
 * @param count en los clientes inactivos; null en los demás
 */
public record RouteWarning(Code code, Integer minutes, Integer count) {

	public enum Code {

		/** Termina después de la salida. */
		OVER_WORKDAY,
		/** Le sobra tiempo de visita para la meta. */
		OVER_TARGET,
		/** Le falta tiempo de visita para la meta. */
		UNDER_TARGET, NO_LUNCH,
		/** Tiene clientes que ya no se pueden visitar. */
		INACTIVE_CUSTOMERS

	}

	static RouteWarning minutes(Code code, int minutes) {
		return new RouteWarning(code, minutes, null);
	}

	static RouteWarning count(Code code, int count) {
		return new RouteWarning(code, null, count);
	}

}
