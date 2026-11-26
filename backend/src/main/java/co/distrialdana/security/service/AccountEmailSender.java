package co.distrialdana.security.service;

/**
 * Los correos que pide security directamente. Por ahora los envía Spring Mail; cuando exista el módulo de
 * notificaciones (cola de correos y plantillas), se cambia la implementación sin tocar el registro.
 */
public interface AccountEmailSender {

	/** El código de 6 dígitos para activar la cuenta. Nunca se guarda ni se escribe en los registros. */
	void sendActivationCode(String email, String firstName, String code);

	/** El código de 6 dígitos para cambiar la contraseña. */
	void sendPasswordResetCode(String email, String firstName, String code);

	/** Alguien intentó registrarse con un correo que ya tiene cuenta. La API responde igual que si fuera nuevo. */
	void sendAlreadyRegistered(String email);

	/** Aviso de que la contraseña cambió con la sesión abierta, por si no fue la persona. */
	void sendPasswordChanged(String email, String firstName);

	/** El código de 6 dígitos para confirmar el correo nuevo. Va al correo nuevo. */
	void sendEmailChangeCode(String newEmail, String firstName, String code);

	/** Alguien quiso cambiar el correo de su cuenta a este, que ya tiene otra cuenta. No lleva código. */
	void sendEmailInUse(String email);

	/** Aviso al correo anterior de que la cuenta ahora usa otro, con el nuevo enmascarado. */
	void sendEmailChanged(String oldEmail, String firstName, String maskedNewEmail);

}
