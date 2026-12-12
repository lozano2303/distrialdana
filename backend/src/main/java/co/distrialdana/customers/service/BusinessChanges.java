package co.distrialdana.customers.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import co.distrialdana.customers.persistence.BusinessChangeStatus;
import co.distrialdana.customers.persistence.BusinessChangeType;
import co.distrialdana.customers.service.ReviewViews.BranchView;

/**
 * La tabla {@code customers.business_change_request}. Todo lo que cambia un negocio aprobado bloquea primero su registro
 * ({@code lockRegistration}) y después lo demás: las operaciones a la vez van una detrás de otra y no se traban.
 */
@Component
class BusinessChanges {

	private static final String COLUMNS = """
			business_change_request_id, business_registration_id, business_registration_branch_id, change_type::text,
			status::text, legal_name, business_name, address, neighborhood, municipality_id, latitude, longitude,
			review_note, version, created_at
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final Clock clock;

	BusinessChanges(NamedParameterJdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/**
	 * @param branchId null en la información principal y en una sucursal nueva sin aprobar
	 * @param branch null solo en la información principal
	 */
	record BusinessChange(UUID id, UUID registrationId, Long branchId, BusinessChangeType type,
			BusinessChangeStatus status, String legalName, String businessName, BranchView branch, String reviewNote,
			int version, Instant createdAt) {

		String address() {
			return branch == null ? null : branch.address();
		}

	}

	void lockRegistration(UUID registrationId) {
		jdbc.query("""
				select 1 from customers.business_registration where business_registration_id = :id for update""",
				new MapSqlParameterSource("id", registrationId), (rs, n) -> 1);
	}

	/** Bloquea el registro más reciente de la cuenta y devuelve su identificador. */
	Optional<UUID> lockLatestRegistration(UUID userId) {
		return jdbc.queryForList("""
				select business_registration_id from customers.business_registration where app_user_id = :userId
				order by created_at desc limit 1 for update""", new MapSqlParameterSource("userId", userId), UUID.class)
			.stream()
			.findFirst();
	}

	BusinessChange add(UUID registrationId, BusinessChangeType type, Long branchId, String legalName,
			String businessName, BranchView branch) {
		MapSqlParameterSource params = new MapSqlParameterSource("registrationId", registrationId)
			.addValue("type", type.name())
			.addValue("branchId", branchId)
			.addValue("legalName", legalName)
			.addValue("businessName", businessName)
			.addValue("address", branch == null ? null : branch.address())
			.addValue("neighborhood", branch == null ? null : branch.neighborhood())
			.addValue("municipalityId", branch == null ? null : branch.municipalityId())
			.addValue("latitude", branch == null ? null : branch.latitude())
			.addValue("longitude", branch == null ? null : branch.longitude())
			.addValue("now", now());
		return jdbc.queryForObject("""
				insert into customers.business_change_request (business_registration_id, business_registration_branch_id,
				  change_type, legal_name, business_name, address, neighborhood, municipality_id, latitude, longitude,
				  created_at, updated_at)
				values (:registrationId, :branchId, cast(:type as customers.business_change_type_enum), :legalName,
				  :businessName, :address, :neighborhood, :municipalityId, :latitude, :longitude, :now, :now)
				returning
				""" + COLUMNS, params, (rs, n) -> change(rs));
	}

	Optional<BusinessChange> find(UUID changeId) {
		return jdbc.query("select " + COLUMNS
				+ "from customers.business_change_request where business_change_request_id = :id",
				new MapSqlParameterSource("id", changeId), (rs, n) -> change(rs))
			.stream()
			.findFirst();
	}

	/** Los abiertos de un negocio y, en cada sección sin uno abierto, el último si se rechazó. */
	List<BusinessChange> visibleToOwner(UUID registrationId) {
		return jdbc.query("""
				with latest as (
				  select c.*, row_number() over (section order by created_at desc, business_change_request_id desc) as position,
				         bool_or(status in ('pending', 'new_customer')) over section as has_open
				  from customers.business_change_request c where business_registration_id = :id
				  window section as (partition by change_type,
				      case when change_type = 'branch_update' then business_registration_branch_id end))
				select
				""" + COLUMNS + """
				from latest where status in ('pending', 'new_customer') or (status = 'rejected' and position = 1 and not has_open)
				order by created_at, business_change_request_id""", new MapSqlParameterSource("id", registrationId),
				(rs, n) -> change(rs));
	}

	/**
	 * Lo que decidió quien lo revisó.
	 *
	 * @param branchId la sucursal que quedó, al aprobar una nueva; null en lo demás
	 */
	void close(UUID changeId, BusinessChangeStatus status, UUID reviewer, String note, Boolean syncErp, Long branchId) {
		jdbc.update("""
				update customers.business_change_request
				set status = cast(:status as customers.business_change_status_enum), reviewed_by = :reviewer,
				  reviewed_at = :now, review_note = :note, sync_erp = cast(:syncErp as boolean),
				  business_registration_branch_id = coalesce(cast(:branchId as bigint), business_registration_branch_id),
				  updated_at = :now, version = version + 1
				where business_change_request_id = :id""", new MapSqlParameterSource("id", changeId)
			.addValue("status", status.name())
			.addValue("reviewer", reviewer)
			.addValue("note", note)
			.addValue("syncErp", syncErp)
			.addValue("branchId", branchId)
			.addValue("now", now()));
	}

	void cancel(UUID changeId) {
		cancelWhere("business_change_request_id = :id", changeId);
	}

	/** Se retiró el registro: lo que estaba por revisar ya no aplica. */
	void cancelOpen(UUID registrationId) {
		cancelWhere("business_registration_id = :id", registrationId);
	}

	/** Se deshabilitó la sucursal. */
	void cancelOpenOfBranch(long branchId) {
		cancelWhere("business_registration_branch_id = :id", branchId);
	}

	private void cancelWhere(String condition, Object id) {
		jdbc.update("""
				update customers.business_change_request set status = 'cancelled', updated_at = :now, version = version + 1
				where status in ('pending', 'new_customer') and
				""" + condition, new MapSqlParameterSource("id", id).addValue("now", now()));
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private static BusinessChange change(ResultSet rs) throws SQLException {
		BusinessChangeType type = BusinessChangeType.valueOf(rs.getString("change_type"));
		return new BusinessChange(rs.getObject("business_change_request_id", UUID.class),
				rs.getObject("business_registration_id", UUID.class),
				rs.getObject("business_registration_branch_id", Long.class), type,
				BusinessChangeStatus.valueOf(rs.getString("status")), rs.getString("legal_name"),
				rs.getString("business_name"),
				type == BusinessChangeType.main_info ? null
						: new BranchView(rs.getString("address"), rs.getString("neighborhood"),
								rs.getInt("municipality_id"), rs.getBigDecimal("latitude"),
								rs.getBigDecimal("longitude")),
				rs.getString("review_note"), rs.getInt("version"), rs.getTimestamp("created_at").toInstant());
	}

}
