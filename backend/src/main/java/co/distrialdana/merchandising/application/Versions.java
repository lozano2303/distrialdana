package co.distrialdana.merchandising.application;

import org.springframework.http.HttpStatus;

import co.distrialdana.platform.ApiException;

/** El ETag de lo que se edita y su If-Match: nadie pisa lo que otra persona guardó primero. */
final class Versions {

	private Versions() {
	}

	static String tag(int version) {
		return "\"" + version + "\"";
	}

	/** 428 si falta el If-Match; 412 si no es la versión actual. */
	static void require(String ifMatch, int version, String whatChanged) {
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta el If-Match",
					"Envía el encabezado If-Match con el ETag que recibiste al leer.");
		}
		String seen = ifMatch.strip();
		if (!tag(version).equals(seen.startsWith("W/") ? seen.substring(2) : seen)) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Otra persona guardó primero",
					whatChanged + " cambió mientras la editabas. Recarga para ver la versión nueva.");
		}
	}

}
