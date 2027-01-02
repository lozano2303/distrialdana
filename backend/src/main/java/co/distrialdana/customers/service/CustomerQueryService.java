package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import co.distrialdana.customers.service.ReviewViews.PageInfo;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.platform.ApiException;

/**
 * La consulta de clientes para el personal (HU-CUS-001). Solo lectura: los datos vienen del ERP y el personal no los
 * cambia.
 */
@Service
public class CustomerQueryService {

	public static final int MAX_QUERY_LENGTH = 100;

	private final NamedParameterJdbcTemplate jdbc;

	private final Municipalities municipalities;

	CustomerQueryService(NamedParameterJdbcTemplate jdbc, Municipalities municipalities) {
		this.jdbc = jdbc;
		this.municipalities = municipalities;
	}

	/** Un cliente (contracts/06-customers.yaml, Customer). */
	public record CustomerView(UUID customerId, String erpCode, String businessName, String taxId, String phone,
			String email, int agencyId, Integer municipalityId, String municipalityName, String zone, String address,
			BigDecimal latitude,
			BigDecimal longitude, String salesChannel, boolean active, int deliveryRejections, int falseOrders,
			boolean reservationsSuspended, Instant syncedAt) {
	}

	public record CustomerPage(List<CustomerView> items, PageInfo page) {

		public CustomerPage {
			items = List.copyOf(items);
		}

	}

	/** La sucursal del registro aprobado y si un administrador la deshabilitó (HU-CUS-007). */
	public record BranchState(long branchId, boolean disabled, String disabledReason) {
	}

	/** La cuenta de la plataforma y cuántas sucursales tiene, en total y habilitadas; solo para el administrador (HU-CUS-006). */
	public record AccountRef(UUID userId, int branchCount, int enabledBranchCount) {
	}

	/** La ficha de un cliente. Sin cuenta, {@code branch} y {@code account} no salen. */
	public record CustomerDetail(@JsonUnwrapped CustomerView customer,
			@JsonInclude(JsonInclude.Include.NON_NULL) BranchState branch,
			@JsonInclude(JsonInclude.Include.NON_NULL) AccountRef account) {
	}

	/** Los filtros de la búsqueda; los que vienen en null no filtran. */
	public record Filter(String q, Integer agencyId, Boolean active) {
	}

	/** Cómo se puede ordenar la lista. */
	public enum Sort {

		NAME_ASC("c.business_name, c.erp_code"), NAME_DESC("c.business_name desc, c.erp_code"),
		CODE_ASC("c.erp_code"), CODE_DESC("c.erp_code desc");

		private final String orderBy;

		Sort(String orderBy) {
			this.orderBy = orderBy;
		}

		/** {@code businessName} o {@code erpCode}, con {@code asc} o {@code desc}; cualquier otra cosa es un 400. */
		public static Sort parse(String value) {
			if (value == null || value.isBlank()) {
				return NAME_ASC;
			}
			return switch (value.strip()) {
				case "businessName", "businessName,asc" -> NAME_ASC;
				case "businessName,desc" -> NAME_DESC;
				case "erpCode", "erpCode,asc" -> CODE_ASC;
				case "erpCode,desc" -> CODE_DESC;
				default -> throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_sort", "El orden no es válido",
						"sort acepta businessName o erpCode, con asc o desc.");
			};
		}

	}

	private static final String SELECT = """
			select c.customer_id, c.erp_code, c.business_name, c.tax_id, c.phone, c.email, c.agency_id, c.municipality_id, c.zone,
			       c.address, c.latitude, c.longitude, sc.name as sales_channel, c.is_active, c.synced_at,
			       (select count(*) from customers.customer_incident i
			        where i.customer_id = c.customer_id and i.incident_type = 'delivery_rejection') as delivery_rejections,
			       (select count(*) from customers.customer_incident i
			        where i.customer_id = c.customer_id and i.incident_type = 'false_order') as false_orders,
			       """ + BusinessCustomers.suspended("c.customer_id") + """
			       as reservations_suspended
			from customers.customer c
			left join customers.sales_channel sc using (sales_channel_id)
			""";

	/**
	 * CA1 y CA2: por parte del nombre (sin tildes ni mayúsculas), por el comienzo del código o por el comienzo del
	 * documento sin puntos, guiones ni espacios, activos e inactivos salvo que se filtre.
	 */
	@Transactional(readOnly = true)
	public CustomerPage search(Filter filter, Sort sort, int page, int size) {
		List<String> conditions = new ArrayList<>();
		MapSqlParameterSource params = new MapSqlParameterSource("limit", size).addValue("offset", (long) page * size);
		String q = filter.q() == null ? "" : filter.q().strip();
		if (!q.isEmpty()) {
			// El documento, desde 3 caracteres y solo con sus letras y números: "900.000.001-0" lo encuentra "900000001"
			String document = q.replaceAll("[^0-9A-Za-z]", "");
			String byDocument = document.length() < 3 ? ""
					: " or customers.document_key(c.tax_id) like lower(:document) || '%'";
			conditions.add("""
					(customers.search_key(c.business_name) like '%' || customers.search_key(:q) || '%' escape '\\'
					 or lower(c.erp_code) like lower(:q) || '%' escape '\\'""" + byDocument + ")");
			params.addValue("q", likeLiteral(q)).addValue("document", document);
		}
		if (filter.agencyId() != null) {
			conditions.add("c.agency_id = :agencyId");
			params.addValue("agencyId", filter.agencyId());
		}
		if (filter.active() != null) {
			conditions.add("c.is_active = :active");
			params.addValue("active", filter.active());
		}
		String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
		Long total = Objects.requireNonNullElse(
				jdbc.queryForObject("select count(*) from customers.customer c" + where, params, Long.class), 0L);
		List<CustomerView> items = withMunicipalityNames(jdbc.query(SELECT + where + " order by " + sort.orderBy
				+ " limit :limit offset :offset", params, (rs, n) -> view(rs)));
		return new CustomerPage(items, new PageInfo(page, size, total, (total + size - 1) / size));
	}

	/** La ficha, con su sucursal y, solo si {@code withAccount}, la cuenta a la que pertenece. */
	@Transactional(readOnly = true)
	public Optional<CustomerDetail> find(UUID customerId, boolean withAccount) {
		MapSqlParameterSource params = new MapSqlParameterSource("id", customerId);
		Optional<CustomerView> customer = withMunicipalityNames(
				jdbc.query(SELECT + " where c.customer_id = :id", params, (rs, n) -> view(rs)))
			.stream()
			.findFirst();
		return customer.map(found -> jdbc.query("""
				select b.business_registration_branch_id, b.disabled_reason, r.app_user_id,
				       (select count(*) from customers.business_registration_branch o
				        where o.business_registration_id = r.business_registration_id) as branch_count,
				       (select count(*) from customers.business_registration_branch o
				        where o.business_registration_id = r.business_registration_id
				          and o.disabled_at is null) as enabled_branch_count
				from customers.business_registration_branch b
				join customers.business_registration r using (business_registration_id)
				where b.customer_id = :id and r.status = 'approved'""", params, (rs, n) -> {
			String reason = rs.getString("disabled_reason");
			return new CustomerDetail(found,
					new BranchState(rs.getLong("business_registration_branch_id"), reason != null, reason),
					withAccount ? new AccountRef(rs.getObject("app_user_id", UUID.class), rs.getInt("branch_count"),
							rs.getInt("enabled_branch_count")) : null);
		}).stream().findFirst().orElseGet(() -> new CustomerDetail(found, null, null)));
	}

	static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "customer_not_found", "No encontramos el cliente",
				"El cliente no existe.");
	}

	static void requireCustomer(NamedParameterJdbcTemplate jdbc, UUID customerId) {
		if (!Boolean.TRUE.equals(
				jdbc.queryForObject("select exists (select 1 from customers.customer where customer_id = :customerId)",
						new MapSqlParameterSource("customerId", customerId), Boolean.class))) {
			throw notFound();
		}
	}

	/** Los nombres de los municipios los da locations, por su interfaz pública. */
	private List<CustomerView> withMunicipalityNames(List<CustomerView> views) {
		Map<Integer, String> names = municipalities.names(
				views.stream().map(CustomerView::municipalityId).filter(Objects::nonNull).collect(Collectors.toSet()));
		return views.stream()
			.map(c -> new CustomerView(c.customerId(), c.erpCode(), c.businessName(), c.taxId(), c.phone(), c.email(),
					c.agencyId(),
					c.municipalityId(), c.municipalityId() == null ? null : names.get(c.municipalityId()), c.zone(),
					c.address(), c.latitude(), c.longitude(), c.salesChannel(), c.active(), c.deliveryRejections(),
					c.falseOrders(), c.reservationsSuspended(), c.syncedAt()))
			.toList();
	}

	/** Un % o un _ que escriba el usuario se busca tal cual, no como comodín. */
	private static String likeLiteral(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static CustomerView view(java.sql.ResultSet rs) throws java.sql.SQLException {
		var syncedAt = rs.getTimestamp("synced_at");
		return new CustomerView(rs.getObject("customer_id", UUID.class), rs.getString("erp_code"),
				rs.getString("business_name"), rs.getString("tax_id"), rs.getString("phone"), rs.getString("email"),
				rs.getInt("agency_id"),
				rs.getObject("municipality_id", Integer.class), null, rs.getString("zone"), rs.getString("address"),
				rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"), rs.getString("sales_channel"),
				rs.getBoolean("is_active"), rs.getInt("delivery_rejections"), rs.getInt("false_orders"),
				rs.getBoolean("reservations_suspended"), syncedAt == null ? null : syncedAt.toInstant());
	}

}
