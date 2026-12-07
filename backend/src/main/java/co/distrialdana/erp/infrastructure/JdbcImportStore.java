package co.distrialdana.erp.infrastructure;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import co.distrialdana.erp.application.ImportStore;
import co.distrialdana.erp.domain.ImportStatus;
import co.distrialdana.erp.domain.Issue;
import co.distrialdana.erp.domain.IssueSeverity;
import co.distrialdana.erp.domain.ReportType;

/** Las importaciones en PostgreSQL (11-erp-integration.dbml). */
@Repository
class JdbcImportStore implements ImportStore {

	private static final String COLUMNS = """
			select erp_import_id, report_type, source, status, file_name, cutoff_date, stored_file_id, uploaded_by,
			       rows_read, rows_loaded, rows_with_errors, rows_with_warnings, failure_reason, finished_at, created_at
			from erp_integration.erp_import
			""";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcImportStore(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public UUID create(ReportType type, UUID fileId, String fileName, String sha256, LocalDate cutoffDate,
			UUID uploadedBy, Instant now) {
		return jdbc.queryForObject("""
				insert into erp_integration.erp_import (report_type, stored_file_id, file_name, file_hash, cutoff_date,
				  uploaded_by, created_at, updated_at)
				values (cast(:type as erp_integration.report_type_enum), :fileId, :fileName, :hash, :cutoff, :userId,
				  :now, :now)
				returning erp_import_id""", new MapSqlParameterSource("type", type.name()).addValue("fileId", fileId)
			.addValue("fileName", fileName)
			.addValue("hash", sha256)
			.addValue("cutoff", Date.valueOf(cutoffDate))
			.addValue("userId", uploadedBy)
			.addValue("now", Timestamp.from(now)), UUID.class);
	}

	@Override
	public Optional<ImportRow> find(UUID importId) {
		return jdbc.query(COLUMNS + "where erp_import_id = :id", new MapSqlParameterSource("id", importId),
				(rs, n) -> row(rs)).stream().findFirst();
	}

	@Override
	public Optional<UUID> sameFile(ReportType type, String sha256) {
		return jdbc.queryForList("""
				select erp_import_id from erp_integration.erp_import
				where report_type = cast(:type as erp_integration.report_type_enum) and file_hash = :hash
				  and status <> 'rejected'
				order by created_at limit 1""", new MapSqlParameterSource("type", type.name()).addValue("hash", sha256),
				UUID.class).stream().findFirst();
	}

	@Override
	public Page<ImportRow> list(ReportType type, ImportStatus status, int page, int size) {
		String where = """
				where (cast(:type as text) is null or report_type = cast(cast(:type as text) as erp_integration.report_type_enum))
				  and (cast(:status as text) is null or status = cast(cast(:status as text) as erp_integration.import_status_enum))
				""";
		MapSqlParameterSource params = new MapSqlParameterSource("type", type == null ? null : type.name())
			.addValue("status", status == null ? null : status.name())
			.addValue("limit", size)
			.addValue("offset", (long) page * size);
		long total = Objects.requireNonNullElse(
				jdbc.queryForObject("select count(*) from erp_integration.erp_import " + where, params, Long.class), 0L);
		List<ImportRow> items = jdbc.query(COLUMNS + where + "order by created_at desc, erp_import_id desc "
				+ "limit :limit offset :offset", params, (rs, n) -> row(rs));
		return new Page<>(items, page, size, total);
	}

	@Override
	public Page<Issue> issues(UUID importId, IssueSeverity severity, int page, int size) {
		String where = """
				where erp_import_id = :id
				  and (cast(:severity as text) is null or severity = cast(cast(:severity as text) as erp_integration.issue_severity_enum))
				""";
		MapSqlParameterSource params = new MapSqlParameterSource("id", importId)
			.addValue("severity", severity == null ? null : severity.name())
			.addValue("limit", size)
			.addValue("offset", (long) page * size);
		long total = Objects.requireNonNullElse(jdbc.queryForObject(
				"select count(*) from erp_integration.erp_import_issue " + where, params, Long.class), 0L);
		List<Issue> items = jdbc.query("""
				select row_number, severity, field, detail from erp_integration.erp_import_issue
				""" + where + "order by row_number nulls first, erp_import_issue_id limit :limit offset :offset",
				params, (rs, n) -> {
					int number = rs.getInt("row_number");
					return new Issue(rs.wasNull() ? null : number, IssueSeverity.valueOf(rs.getString("severity")),
							rs.getString("field"), rs.getString("detail"));
				});
		return new Page<>(items, page, size, total);
	}

	@Override
	public Optional<ImportRow> claimNext(Instant now) {
		Optional<UUID> next = jdbc.queryForList("""
				select erp_import_id from erp_integration.erp_import where status = 'received'
				order by created_at limit 1 for update skip locked""", new MapSqlParameterSource(), UUID.class)
			.stream()
			.findFirst();
		next.ifPresent(id -> jdbc.update("""
				update erp_integration.erp_import set status = 'processing', started_at = :now, updated_at = :now
				where erp_import_id = :id""", new MapSqlParameterSource("id", id).addValue("now", Timestamp.from(now))));
		return next.flatMap(this::find);
	}

	@Override
	public int release(Instant stuckSince) {
		return jdbc.update("""
				update erp_integration.erp_import set status = 'received', started_at = null, updated_at = now()
				where status = 'processing' and started_at < :since""",
				new MapSqlParameterSource("since", Timestamp.from(stuckSince)));
	}

	@Override
	public void finish(UUID importId, ImportStatus status, int rowsRead, int rowsLoaded, List<Issue> issues,
			Instant now) {
		jdbc.batchUpdate("""
				insert into erp_integration.erp_import_issue (erp_import_id, row_number, severity, field, detail,
				  created_at)
				values (:id, :row, cast(:severity as erp_integration.issue_severity_enum), :field, :detail, :now)""",
				issues.stream()
					.map(issue -> new MapSqlParameterSource("id", importId).addValue("row", issue.rowNumber())
						.addValue("severity", issue.severity().name())
						.addValue("field", issue.field())
						.addValue("detail", issue.detail())
						.addValue("now", Timestamp.from(now)))
					.toArray(SqlParameterSource[]::new));
		jdbc.update("""
				update erp_integration.erp_import
				set status = cast(:status as erp_integration.import_status_enum), rows_read = :read,
				    rows_loaded = :loaded, rows_with_errors = :errors, rows_with_warnings = :warnings,
				    finished_at = :now, updated_at = :now
				where erp_import_id = :id""", new MapSqlParameterSource("id", importId)
			.addValue("status", status.name())
			.addValue("read", rowsRead)
			.addValue("loaded", rowsLoaded)
			.addValue("errors", rows(issues, IssueSeverity.error))
			.addValue("warnings", rows(issues, IssueSeverity.warning))
			.addValue("now", Timestamp.from(now)));
	}

	@Override
	public void fail(UUID importId, ImportStatus status, String reason, Instant now) {
		jdbc.update("""
				update erp_integration.erp_import
				set status = cast(:status as erp_integration.import_status_enum), failure_reason = :reason,
				    started_at = coalesce(started_at, :now), finished_at = :now, updated_at = :now
				where erp_import_id = :id""", new MapSqlParameterSource("id", importId)
			.addValue("status", status.name())
			.addValue("reason", reason.length() > 500 ? reason.substring(0, 500) : reason)
			.addValue("now", Timestamp.from(now)));
	}

	/** Cuántas filas distintas tienen inconsistencias de esa gravedad; las de todo el archivo no cuentan. */
	private static long rows(List<Issue> issues, IssueSeverity severity) {
		return issues.stream()
			.filter(issue -> issue.severity() == severity)
			.map(Issue::rowNumber)
			.filter(Objects::nonNull)
			.distinct()
			.count();
	}

	private static ImportRow row(ResultSet rs) throws SQLException {
		Date cutoff = rs.getDate("cutoff_date");
		Timestamp finished = rs.getTimestamp("finished_at");
		return new ImportRow(rs.getObject("erp_import_id", UUID.class), ReportType.valueOf(rs.getString("report_type")),
				rs.getString("source"), ImportStatus.valueOf(rs.getString("status")), rs.getString("file_name"),
				cutoff == null ? null : cutoff.toLocalDate(), rs.getObject("stored_file_id", UUID.class),
				rs.getObject("uploaded_by", UUID.class), rs.getInt("rows_read"), rs.getInt("rows_loaded"),
				rs.getInt("rows_with_errors"), rs.getInt("rows_with_warnings"), rs.getString("failure_reason"),
				finished == null ? null : finished.toInstant(), rs.getTimestamp("created_at").toInstant());
	}

}
