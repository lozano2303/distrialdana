package co.distrialdana.platform;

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

	public ApiException(HttpStatus status, String code, String title, String detail) {
		super(detail);
		this.status = status;
		this.code = code;
		this.title = title;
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

}
