package co.distrialdana.customers.service;

import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/** La búsqueda de clientes por lo que escribe el personal: la misma en Clientes y en las rutas de mercadeo. */
public final class CustomerTextSearch {

	/** Con menos letras y números, el documento no se busca: saldría casi todo. */
	private static final int MIN_DOCUMENT_LENGTH = 3;

	private CustomerTextSearch() {
	}

	/**
	 * La condición sobre {@code customers.customer c}, con sus parámetros: por parte del nombre (sin tildes ni mayúsculas),
	 * por el comienzo del código o por el comienzo del documento sin puntos, guiones ni espacios. Vacía si no escribió nada.
	 */
	public static Optional<String> condition(String query, MapSqlParameterSource params) {
		String q = query == null ? "" : query.strip();
		if (q.isEmpty()) {
			return Optional.empty();
		}
		// El documento, solo con sus letras y números: "900.000.001-0" lo encuentra "900000001"
		String document = q.replaceAll("[^0-9A-Za-z]", "");
		String byDocument = document.length() < MIN_DOCUMENT_LENGTH ? ""
				: " or customers.document_key(c.tax_id) like lower(:document) || '%'";
		params.addValue("q", likeLiteral(q)).addValue("document", document);
		return Optional.of("""
				(customers.search_key(c.business_name) like '%' || customers.search_key(:q) || '%' escape '\\'
				 or lower(c.erp_code) like lower(:q) || '%' escape '\\'""" + byDocument + ")");
	}

	/** Un % o un _ que escriba el usuario se busca tal cual, no como comodín. */
	private static String likeLiteral(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
