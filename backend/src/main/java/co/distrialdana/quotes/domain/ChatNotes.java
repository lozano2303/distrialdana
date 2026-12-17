package co.distrialdana.quotes.domain;

/**
 * Los mensajes del sistema al cambiar de estado (12-ux-ui/quote-chat.md#c4-mensajes-del-sistema). Los ven las dos
 * personas, con el mismo texto.
 */
public final class ChatNotes {

	public static final String TAKEN = "Un asesor tomó la solicitud.";

	public static final String RELEASED = "El asesor la devolvió a pendientes. Otro asesor la va a atender.";

	public static final String PRICED = "La cotización tiene precios.";

	public static final String EXPIRED = "Venció sin respuesta.";

	public static final String RETURNED = "Volvió al carrito para ajustar las cantidades.";

	private ChatNotes() {
	}

	public static String ordered(String orderNumber) {
		return "Se confirmó como el pedido " + orderNumber + ".";
	}

	/** Con el motivo en palabras. El cliente también lo lee: la posible orden falsa dice lo mismo que la inactividad. */
	public static String cancelled(String reason) {
		String why = switch (reason) {
			case "customer_inactive", "possible_false_order" -> "el cliente no respondió";
			default -> "la canceló el cliente";
		};
		return "Se canceló: " + why + ".";
	}

}
