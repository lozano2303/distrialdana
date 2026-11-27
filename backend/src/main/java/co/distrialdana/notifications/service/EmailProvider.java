package co.distrialdana.notifications.service;

/**
 * Quien entrega los correos de la cola (03-notifications.dbml: el proveedor se elige con una Strategy). Hoy hay uno,
 * por SMTP; en local llega a Mailpit.
 */
interface EmailProvider {

	record OutgoingEmail(String to, String subject, String body) {
	}

	/**
	 * Entrega el correo al proveedor. "Enviado" quiere decir que el proveedor lo aceptó, no que llegó.
	 * @return el identificador que dio el proveedor, o null si no da ninguno
	 * @throws RuntimeException si el proveedor no lo aceptó: se vuelve a intentar más tarde
	 */
	String send(OutgoingEmail email);

}
