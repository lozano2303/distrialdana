package co.distrialdana.platform;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.support.SQLExceptionSubclassTranslator;
import org.springframework.jdbc.support.SQLExceptionTranslator;

/**
 * Spring no conoce el código con el que PostgreSQL avisa que se acabó la espera por un bloqueo ({@code lock_timeout}) y
 * saldría como un error del servidor. Aquí se vuelve un choque entre dos cambios, que la API responde con 409.
 */
@Configuration(proxyBeanMethods = false)
class JdbcErrorsConfig {

	private static final String LOCK_NOT_AVAILABLE = "55P03";

	@Bean
	SQLExceptionTranslator sqlExceptionTranslator() {
		SQLExceptionSubclassTranslator translator = new SQLExceptionSubclassTranslator();
		translator.setCustomTranslator((task, sql, ex) -> LOCK_NOT_AVAILABLE.equals(ex.getSQLState())
				? new CannotAcquireLockException(task, ex) : null);
		return translator;
	}

}
