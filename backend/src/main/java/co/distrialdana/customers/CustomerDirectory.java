package co.distrialdana.customers;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.service.CustomerTextSearch;
import co.distrialdana.locations.Municipalities;

/**
 * Lo que merchandising puede saber de los clientes para visitarlos: cómo se llaman, dónde quedan y si hoy se pueden
 * visitar. Sin teléfono, correo, documento ni contadores.
 */
@Service
public class CustomerDirectory {

	public enum Status {

		ACTIVE,
		/** Inactivo en el ERP. */
		INACTIVE,
		/** El administrador le deshabilitó la sucursal (HU-CUS-007). */
		DISABLED

	}

	public record Entry(UUID customerId, String businessName, String address, String municipalityName, String zone,
			String salesChannel, Status status) {
	}

	public record EntryPage(List<Entry> items, long total) {

		public EntryPage {
			items = List.copyOf(items);
		}

	}

	private static final String BRANCH_DISABLED = """
			exists (select 1 from customers.business_registration_branch b
			        join customers.business_registration r using (business_registration_id)
			        where b.customer_id = c.customer_id and r.status = 'approved' and b.disabled_at is not null)""";

	private static final String SELECT = """
			select c.customer_id, c.business_name, c.address, c.municipality_id, c.zone, sc.name as sales_channel,
			       case when not c.is_active then 'INACTIVE' when\s""" + BRANCH_DISABLED + """
			            then 'DISABLED' else 'ACTIVE' end as status
			from customers.customer c
			left join customers.sales_channel sc using (sales_channel_id)
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final Municipalities municipalities;

	CustomerDirectory(NamedParameterJdbcTemplate jdbc, Municipalities municipalities) {
		this.jdbc = jdbc;
		this.municipalities = municipalities;
	}

	/** Los que no existen no aparecen. */
	@Transactional(readOnly = true)
	public List<Entry> find(Collection<UUID> customerIds) {
		if (customerIds.isEmpty()) {
			return List.of();
		}
		return read(SELECT + " where c.customer_id in (:ids)",
				new MapSqlParameterSource("ids", Set.copyOf(customerIds)));
	}

	/**
	 * Los que hoy se pueden visitar, por nombre.
	 *
	 * @param query parte del nombre, comienzo del código o comienzo del documento, como en Clientes; o null
	 * @param municipalityId o null para todos
	 */
	@Transactional(readOnly = true)
	public EntryPage searchActive(String query, Integer municipalityId, int page, int size) {
		MapSqlParameterSource params = new MapSqlParameterSource("limit", size).addValue("offset", (long) page * size)
			.addValue("municipalityId", municipalityId);
		String where = " where c.is_active and not " + BRANCH_DISABLED
				+ CustomerTextSearch.condition(query, params).map(text -> " and " + text).orElse("")
				+ (municipalityId == null ? "" : " and c.municipality_id = :municipalityId");
		Long total = jdbc.queryForObject("select count(*) from customers.customer c" + where, params, Long.class);
		return new EntryPage(read(SELECT + where + " order by c.business_name, c.erp_code limit :limit offset :offset",
				params), Objects.requireNonNullElse(total, 0L));
	}

	private record Row(Entry entry, Integer municipalityId) {
	}

	private List<Entry> read(String sql, MapSqlParameterSource params) {
		List<Row> rows = jdbc.query(sql, params, (rs, n) -> row(rs));
		Map<Integer, String> names = municipalities
			.names(rows.stream().map(Row::municipalityId).filter(Objects::nonNull).collect(Collectors.toSet()));
		return rows.stream().map(row -> {
			Entry entry = row.entry();
			return new Entry(entry.customerId(), entry.businessName(), entry.address(),
					row.municipalityId() == null ? null : names.get(row.municipalityId()), entry.zone(),
					entry.salesChannel(), entry.status());
		}).toList();
	}

	private static Row row(ResultSet rs) throws SQLException {
		return new Row(new Entry(rs.getObject("customer_id", UUID.class), rs.getString("business_name"),
				rs.getString("address"), null, rs.getString("zone"), rs.getString("sales_channel"),
				Status.valueOf(rs.getString("status"))), rs.getObject("municipality_id", Integer.class));
	}

}
