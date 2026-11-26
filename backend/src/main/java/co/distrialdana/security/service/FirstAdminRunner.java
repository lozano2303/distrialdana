package co.distrialdana.security.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Revisa el primer administrador al arrancar. Solo en el proceso api, para que no llegue un correo por cada proceso. */
@Component
@Profile("api")
class FirstAdminRunner implements ApplicationRunner {

	private static final Logger LOG = LoggerFactory.getLogger(FirstAdminRunner.class);

	private final FirstAdminService firstAdmin;

	private final String email;

	FirstAdminRunner(FirstAdminService firstAdmin,
			@Value("${distrialdana.security.bootstrap-admin-email:}") String email) {
		this.firstAdmin = firstAdmin;
		this.email = email;
	}

	@Override
	public void run(ApplicationArguments args) {
		// El registro dice qué pasó, nunca el correo
		switch (firstAdmin.ensureFirstAdmin(email)) {
			case CODE_SENT -> LOG.info("Primer administrador: se envió el código para poner la contraseña");
			case CUSTOMER_ACCOUNT -> LOG.warn("Primer administrador: el correo configurado es de un cliente; no se hizo nada");
			case INACTIVE_ACCOUNT -> LOG.warn("Primer administrador: la cuenta de ese correo no está activa; no se hizo nada");
			case NO_EMAIL, ADMIN_ALREADY_USED -> LOG.debug("Primer administrador: no hace falta");
		}
	}

}
