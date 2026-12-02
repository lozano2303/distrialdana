package co.distrialdana.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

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

}
