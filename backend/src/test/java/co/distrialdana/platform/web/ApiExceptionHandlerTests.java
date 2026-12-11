package co.distrialdana.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Los choques con la base no son errores del servidor (hallazgo B-01 de la revisión técnica): una llave única, una
 * restricción o un cambio que llegó primero responden 409 con el código conflict, sin detalles internos.
 */
class ApiExceptionHandlerTests {

	private final ApiExceptionHandler handler = new ApiExceptionHandler();

	private static void assertConflict(ResponseEntity<ProblemDetail> response) {
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		ProblemDetail problem = response.getBody();
		assertThat(problem).isNotNull();
		assertThat(problem.getProperties()).containsEntry("code", "conflict");
		assertThat(problem.getTitle()).isNotBlank();
		// Nada de la base: ni el nombre de la restricción ni los valores
		assertThat(problem.getDetail()).doesNotContain("uq_", "violates", "Key (");
	}

	@Test
	void aUniqueKeyOrConstraintViolationIsAConflict() {
		assertConflict(handler.handleDataIntegrityViolation(new DuplicateKeyException(
				"ERROR: duplicate key value violates unique constraint \"uq_brand_name\" Key (name)=(Galletas)")));
		assertConflict(handler.handleDataIntegrityViolation(
				new DataIntegrityViolationException("violates check constraint \"ck_presentation_units\"")));
	}

	@Test
	void aChangeThatArrivedFirstIsAConflict() {
		assertConflict(handler.handleOptimisticLockingFailure(new OptimisticLockingFailureException("version 3")));
		assertConflict(handler.handleOptimisticLockingFailure(
				new ObjectOptimisticLockingFailureException("co.distrialdana.catalog.persistence.Product", 7L)));
	}

	/**
	 * Hallazgo F-04 de las pruebas de ruptura: con la base caída, cada petición esperaba 30 s y terminaba en 500. Ahora
	 * el pool se rinde en 3 s y la respuesta es 503 con Retry-After.
	 */
	@Test
	void withoutTheDatabaseTheAnswerIs503() {
		for (Exception down : List.of(new CannotCreateTransactionException("Could not open JPA EntityManager"),
				new CannotGetJdbcConnectionException("Failed to obtain JDBC Connection"))) {
			ResponseEntity<ProblemDetail> response = handler.handleDatabaseUnavailable(down);
			assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
			assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
			assertThat(response.getBody()).isNotNull();
			assertThat(response.getBody().getProperties()).containsEntry("code", "service_unavailable");
			assertThat(response.getBody().getDetail()).doesNotContain("JDBC", "JPA");
		}
	}

}
