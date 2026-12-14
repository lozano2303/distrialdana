package co.distrialdana.platform.web;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import co.distrialdana.platform.ApiException;

/** Convierte los errores en Problem Details con el código propio de la plataforma (07-api/guidelines.md#errores). */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	private static final int DATABASE_RETRY_AFTER_SECONDS = 5;

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ProblemDetail> handleApiException(ApiException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
		problem.setTitle(ex.getTitle());
		problem.setType(type(ex.getCode()));
		problem.setProperty("code", ex.getCode());
		ex.getProperties().forEach(problem::setProperty);
		ResponseEntity.BodyBuilder response = ResponseEntity.status(ex.getStatus());
		ex.getRetryAfter()
			.ifPresent(wait -> response.header(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, wait.toSeconds()))));
		return response.body(problem);
	}

	/**
	 * Una llave única, una llave foránea o un CHECK que la base rechaza: casi siempre dos peticiones a la vez que los
	 * servicios no alcanzaron a ver (hallazgo B-01). No es un error del servidor; la persona vuelve a cargar e intenta.
	 * El detalle de la base (restricción y valores) no sale de la API.
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ProblemDetail> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
		log.info("Choque con una restricción de la base: {}", ex.getClass().getSimpleName());
		return conflict();
	}

	/**
	 * Otro cambio llegó primero a la misma fila (@Version), o la tuvo bloqueada más de lo que se espera por ella. Las
	 * rutas con If-Match ya responden 412 antes.
	 */
	@ExceptionHandler(ConcurrencyFailureException.class)
	ResponseEntity<ProblemDetail> handleConcurrencyFailure(ConcurrencyFailureException ex) {
		log.info("Cambio simultáneo sobre la misma fila: {}", ex.getClass().getSimpleName());
		return conflict();
	}

	/**
	 * La base no responde: el pool no consiguió conexión en su tiempo (3 s). Es pasajero, así que 503 con Retry-After en
	 * vez de 500 (hallazgo F-04 de las pruebas de ruptura). El detalle de la base no sale de la API.
	 */
	@ExceptionHandler({ CannotCreateTransactionException.class, DataAccessResourceFailureException.class })
	ResponseEntity<ProblemDetail> handleDatabaseUnavailable(Exception ex) {
		log.warn("La base no respondió: {}", ex.getClass().getSimpleName());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
				"Tenemos un problema momentáneo. Intenta de nuevo en unos segundos.");
		problem.setTitle("El servicio no está disponible");
		problem.setType(type("service_unavailable"));
		problem.setProperty("code", "service_unavailable");
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
			.header(HttpHeaders.RETRY_AFTER, String.valueOf(DATABASE_RETRY_AFTER_SECONDS))
			.body(problem);
	}

	private static ResponseEntity<ProblemDetail> conflict() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"Otro cambio llegó primero o ya existe un registro igual. Vuelve a cargar e inténtalo de nuevo.");
		problem.setTitle("No se pudo guardar el cambio");
		problem.setType(type("conflict"));
		problem.setProperty("code", "conflict");
		return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Revisa los campos marcados.");
		problem.setTitle("Los datos no son válidos");
		problem.setType(type("validation_failed"));
		problem.setProperty("code", "validation_failed");
		List<Map<String, String>> errors = ex.getBindingResult()
			.getFieldErrors()
			.stream()
			.map(error -> Map.of("field", error.getField(), "message", String.valueOf(error.getDefaultMessage())))
			.toList();
		problem.setProperty("errors", errors);
		return ResponseEntity.badRequest().body(problem);
	}

	/**
	 * Un parámetro de la ruta o de la consulta que no se puede convertir (?size=abc, un UUID mal escrito). Antes salía
	 * como "el cuerpo no es JSON", aunque la petición no tuviera cuerpo (hallazgo F-06 de las pruebas de ruptura).
	 */
	@Override
	protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		String name = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName()
				: ex.getPropertyName();
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
				name == null ? "Un parámetro no es válido." : "El parámetro " + name + " no es válido.");
		problem.setTitle("Un parámetro no es válido");
		problem.setType(type("invalid_parameter"));
		problem.setProperty("code", "invalid_parameter");
		return ResponseEntity.badRequest().body(problem);
	}

	/**
	 * Los demás errores que arma Spring (JSON mal formado, método o tipo de contenido no soportado...) salen con
	 * título en español y con code, como pide el contrato.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
		if (response != null && response.getBody() instanceof ProblemDetail problem && !hasCode(problem)) {
			StandardProblem standard = StandardProblem.of(statusCode.value());
			problem.setTitle(standard.title());
			problem.setDetail(standard.detail());
			problem.setType(type(standard.code()));
			problem.setProperty("code", standard.code());
		}
		return response;
	}

	private static boolean hasCode(ProblemDetail problem) {
		Map<String, Object> properties = problem.getProperties();
		return properties != null && properties.containsKey("code");
	}

	private record StandardProblem(String code, String title, String detail) {

		static StandardProblem of(int status) {
			return switch (status) {
				case 400 -> new StandardProblem("malformed_request", "La petición está mal formada",
						"Revisa que el cuerpo sea un JSON válido, en UTF-8.");
				case 404 -> new StandardProblem("not_found", "No existe", "La ruta o el recurso no existe.");
				case 405 -> new StandardProblem("method_not_allowed", "Método no permitido",
						"Esta ruta no acepta ese método.");
				case 406, 415 -> new StandardProblem("unsupported_media_type", "Formato no soportado",
						"Usa application/json, o multipart/form-data para subir archivos.");
				// El límite general de subida (spring.servlet.multipart); cada categoría revisa además el suyo
				case 413 -> new StandardProblem("file_too_large", "El archivo es muy grande",
						"El máximo para cualquier archivo es 20 MB.");
				default -> new StandardProblem("request_failed", "No se pudo atender la petición",
						"Inténtalo de nuevo más tarde.");
			};
		}

	}

	private static URI type(String code) {
		return URI.create("https://example.com/problems/" + code.replace('_', '-'));
	}

}
