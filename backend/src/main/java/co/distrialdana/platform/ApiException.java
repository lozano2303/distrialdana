package co.distrialdana.platform;

import java.io.Serializable;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;

/**
 * Un error que se le muestra a quien llamó la API, en formato Problem Details (distrialdana-docs,
 * 07-api/guidelines.md#errores). El título y el detalle van en español; el código, en inglés y snake_case.
 */
public class ApiException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final HttpStatus status;

	private final String code;

	private final String title;

	private final Duration retryAfter;

	private final HashMap<String, Serializable> properties = new HashMap<>();

	public ApiException(HttpStatus status, String code, String title, String detail) {
		this(status, code, title, detail, null);
	}

	/** Con el encabezado Retry-After: cuenta bloqueada (423) o límite superado (429). */
	public ApiException(HttpStatus status, String code, String title, String detail, Duration retryAfter) {
		super(detail);
		this.status = status;
		this.code = code;
		this.title = title;
		this.retryAfter = retryAfter;
	}

	/** Agrega un dato al Problem Details, para que quien llama no tenga que leerlo del texto (por ejemplo, cuántas hay). */
	public ApiException with(String property, Serializable value) {
		properties.put(property, value);
		return this;
	}

	public Map<String, Serializable> getProperties() {
		return Collections.unmodifiableMap(properties);
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getCode() {
		return code;
	}

	public String getTitle() {
		return title;
	}

	public Optional<Duration> getRetryAfter() {
		return Optional.ofNullable(retryAfter);
	}

}
