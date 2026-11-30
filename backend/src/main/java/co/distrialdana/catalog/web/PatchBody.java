package co.distrialdana.catalog.web;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;

import co.distrialdana.platform.ApiException;

/**
 * El cuerpo de un PATCH: distingue un campo que no vino (no se cambia) de uno que vino en null (se quita, donde el
 * contrato lo permite). Los errores de forma son 400 validation_failed, como los de los cuerpos con @Valid.
 */
final class PatchBody {

	private final Map<String, Object> values;

	private PatchBody(Map<String, Object> values) {
		this.values = values;
	}

	static PatchBody of(Map<String, Object> values) {
		if (values == null || values.isEmpty()) {
			throw invalid("Manda al menos un campo para cambiar.");
		}
		return new PatchBody(values);
	}

	boolean has(String field) {
		return values.containsKey(field);
	}

	/** Un texto que no puede venir en null ni vacío. Si no vino, null. */
	String text(String field, int maxLength) {
		if (!has(field)) {
			return null;
		}
		String value = nullableText(field, maxLength);
		if (value == null || value.isBlank()) {
			throw invalid(field + " no puede quedar vacío.");
		}
		return value;
	}

	/** Un texto que puede venir en null para quitarlo. */
	String nullableText(String field, int maxLength) {
		Object value = values.get(field);
		if (value == null) {
			return null;
		}
		if (!(value instanceof String text)) {
			throw invalid(field + " debe ser texto.");
		}
		if (text.strip().length() > maxLength) {
			throw invalid(field + " admite máximo " + maxLength + " caracteres.");
		}
		return text;
	}

	/** Un texto que, si viene, cumple el patrón. */
	String text(String field, int maxLength, String pattern) {
		String value = text(field, maxLength);
		if (value != null && !value.matches(pattern)) {
			throw invalid(field + " no tiene el formato esperado.");
		}
		return value;
	}

	Integer integer(String field, int min) {
		if (!has(field)) {
			return null;
		}
		Object value = values.get(field);
		if (!(value instanceof Integer || value instanceof Long) || ((Number) value).longValue() < min
				|| ((Number) value).longValue() > Integer.MAX_VALUE) {
			throw invalid(field + " debe ser un número entero desde " + min + ".");
		}
		return ((Number) value).intValue();
	}

	Long id(String field) {
		Integer value = integer(field, 1);
		return value == null ? null : value.longValue();
	}

	Optional<Boolean> bool(String field) {
		if (!has(field)) {
			return Optional.empty();
		}
		if (!(values.get(field) instanceof Boolean value)) {
			throw invalid(field + " debe ser true o false.");
		}
		return Optional.of(value);
	}

	/** Un UUID que puede venir en null para quitarlo. */
	UUID nullableUuid(String field) {
		Object value = values.get(field);
		if (value == null) {
			return null;
		}
		try {
			return UUID.fromString((String) value);
		}
		catch (ClassCastException | IllegalArgumentException ex) {
			throw invalid(field + " debe ser un UUID.");
		}
	}

	private static ApiException invalid(String detail) {
		return new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "Revisa los datos", detail);
	}

}
