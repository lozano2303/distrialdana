package co.distrialdana.customers.service;

import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.service.ReviewViews.PageInfo;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AuditTrail;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * La lista de cambios para el ERP (HU-CUS-002 CA8): cartera la descarga, la carga en el ERP y marca como cargado lo que
 * cargó. Descargar no marca nada, para que un archivo que no se alcanzó a cargar no se pierda.
 */
@Service
public class ErpChangeService {

	/** El separador que espera Excel en español, donde la coma es decimal. */
	private static final char SEPARATOR = ';';

	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
		.withZone(ZoneId.of("America/Bogota"));

	private static final DateTimeFormatter FILE_DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd")
		.withZone(ZoneId.of("America/Bogota"));

	private static final TypeReference<List<FieldChange>> CHANGES = new TypeReference<>() {
	};

	private final NamedParameterJdbcTemplate jdbc;

	private final AuditTrail audit;

	private final JsonMapper json;

	private final Clock clock;

	ErpChangeService(NamedParameterJdbcTemplate jdbc, AuditTrail audit, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.json = json;
		this.clock = clock;
	}

	public record FieldChange(String field, String erpValue, String newValue) {
	}

	/** Un cambio para el ERP (contracts/06-customers.yaml, ErpChange). */
	public record ErpChangeView(long changeId, UUID customerId, String erpCode, String changeType,
			List<FieldChange> changes, Instant exportedAt, Instant createdAt) {

		public ErpChangeView {
			changes = List.copyOf(changes);
		}

	}

	public record ErpChangePage(List<ErpChangeView> items, PageInfo page) {

		public ErpChangePage {
			items = List.copyOf(items);
		}

	}

	/** El archivo para descargar; se envía en UTF-8. */
	public record Export(String fileName, String content) {
	}

	private record Row(ErpChangeView view, String taxId) {
	}

	/** Los pendientes, los más viejos primero; los cargados, los últimos cargados primero. */
	@Transactional(readOnly = true)
	public ErpChangePage list(boolean exported, int page, int size) {
		MapSqlParameterSource params = new MapSqlParameterSource("limit", size).addValue("offset", (long) page * size);
		String where = exported ? "e.exported_at is not null" : "e.exported_at is null";
		String order = exported ? "e.exported_at desc, e.erp_change_id desc" : "e.created_at, e.erp_change_id";
		Long total = Objects.requireNonNullElse(
				jdbc.queryForObject("select count(*) from customers.erp_change e where " + where, params, Long.class),
				0L);
		List<ErpChangeView> items = rows(where, order, params, true).stream().map(Row::view).toList();
		return new ErpChangePage(items, new PageInfo(page, size, total, (total + size - 1) / size));
	}

	/** Todos los pendientes en CSV, una fila por campo: así cartera ve cada dato al lado del que tiene el ERP. */
	@Transactional(readOnly = true)
	public Export export() {
		StringBuilder csv = new StringBuilder("﻿");
		line(csv, List.of("cambio", "tipo", "codigo_erp", "documento", "campo", "valor_erp", "valor_nuevo", "fecha"));
		for (Row row : rows("e.exported_at is null", "e.created_at, e.erp_change_id", new MapSqlParameterSource(),
				false)) {
			ErpChangeView change = row.view();
			for (FieldChange field : change.changes()) {
				line(csv, List.of(String.valueOf(change.changeId()), change.changeType(), change.erpCode(),
						Objects.toString(row.taxId(), ""), field.field(), Objects.toString(field.erpValue(), ""),
						Objects.toString(field.newValue(), ""), WHEN.format(change.createdAt())));
			}
		}
		return new Export("cambios-erp-" + FILE_DAY.format(clock.instant()) + ".csv",
				csv.toString());
	}

	/** Marca como cargados los que siguen pendientes; los ya cargados se dejan como están. */
	@Transactional
	public void markExported(UUID userId, List<Long> changeIds, InetAddress ip) {
		Set<Long> ids = new TreeSet<>(changeIds);
		List<Long> known = jdbc.queryForList("select erp_change_id from customers.erp_change where erp_change_id in (:ids)",
				new MapSqlParameterSource("ids", ids), Long.class);
		if (known.size() != ids.size()) {
			Set<Long> unknown = new TreeSet<>(ids);
			known.forEach(unknown::remove);
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_change", "Ese cambio no existe",
					"No existen los cambios " + unknown + ". Vuelve a cargar la lista.");
		}
		List<Long> marked = jdbc.queryForList("""
				update customers.erp_change set exported_at = :at, exported_by = :userId
				where erp_change_id in (:ids) and exported_at is null
				returning erp_change_id""",
				new MapSqlParameterSource("ids", ids).addValue("at", java.sql.Timestamp.from(clock.instant()))
					.addValue("userId", userId),
				Long.class);
		// Una entrada por cambio, para encontrarla por el id del cambio
		String after = json.writeValueAsString(Map.of("exported", true));
		marked.forEach(id -> audit.record(userId, "customers", "erp_change.mark_exported", "erp_change",
				id.toString(), null, after, ip));
	}

	private List<Row> rows(String where, String order, MapSqlParameterSource params, boolean paged) {
		return jdbc.query("""
				select e.erp_change_id, e.customer_id, c.erp_code, c.tax_id, e.change_type::text as change_type,
				       e.changes::text as changes, e.exported_at, e.created_at
				from customers.erp_change e
				join customers.customer c using (customer_id)
				where\s""" + where + " order by " + order + (paged ? " limit :limit offset :offset" : ""), params,
				(rs, n) -> {
					var exportedAt = rs.getTimestamp("exported_at");
					return new Row(new ErpChangeView(rs.getLong("erp_change_id"), rs.getObject("customer_id", UUID.class),
							rs.getString("erp_code"), rs.getString("change_type"),
							json.readValue(rs.getString("changes"), CHANGES),
							exportedAt == null ? null : exportedAt.toInstant(), rs.getTimestamp("created_at").toInstant()),
							rs.getString("tax_id"));
				});
	}

	private static void line(StringBuilder csv, List<String> values) {
		List<String> cells = new ArrayList<>(values.size());
		values.forEach(value -> cells.add(cell(value)));
		csv.append(String.join(String.valueOf(SEPARATOR), cells)).append("\r\n");
	}

	/**
	 * Una celda segura: lo que Excel tomaría como fórmula lleva un apóstrofo delante (un número negativo no), y lo que
	 * tiene separador, comillas o saltos de línea va entre comillas.
	 */
	static String cell(String value) {
		String safe = value;
		if (!safe.isEmpty() && "=+@\t\r".indexOf(safe.charAt(0)) >= 0
				|| safe.startsWith("-") && !safe.matches("-\\d+(\\.\\d+)?")) {
			safe = "'" + safe;
		}
		if (safe.indexOf(SEPARATOR) >= 0 || safe.indexOf('"') >= 0 || safe.indexOf('\n') >= 0
				|| safe.indexOf('\r') >= 0 || safe.indexOf(',') >= 0) {
			safe = "\"" + safe.replace("\"", "\"\"") + "\"";
		}
		return safe;
	}

}
