package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.ErpCustomers.ErpCustomer;
import co.distrialdana.customers.ErpCustomers.LoadResult;
import co.distrialdana.customers.ErpCustomers.Notice;
import tools.jackson.databind.json.JsonMapper;

/**
 * Carga el maestro de clientes del ERP (HU-ERP-001, 06-data/erp-reports.md). Va en SQL por tandas: el maestro tiene
 * miles de filas. La plataforma es una fuente más: lo que el cliente dio en su registro aprobado no se pisa.
 */
@Service
public class ErpCustomerLoader {

	private static final Pattern MARKS = Pattern.compile("\\p{M}+");

	private static final Pattern NOT_CODE = Pattern.compile("[^a-z0-9]+");

	private static final Pattern SPACES = Pattern.compile("\\s+");

	private final NamedParameterJdbcTemplate jdbc;

	private final JsonMapper json;

	ErpCustomerLoader(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/** Lo que ya hay de un cliente: si está unido a un registro aprobado, si tiene un cambio pendiente y si no va al ERP. */
	record Existing(UUID customerId, String address, BigDecimal latitude, BigDecimal longitude,
			UUID registrationId, boolean pendingChange, boolean syncDeclined) {
	}

	/** Un campo que el ERP tiene distinto a la plataforma, como lo guarda la lista de cambios. */
	record Change(String field, String erpValue, String newValue) {
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public LoadResult load(List<ErpCustomer> customers, Instant syncedAt) {
		Map<String, Short> channels = channels(customers);
		Map<String, Existing> existing = existing(customers);
		Timestamp now = Timestamp.from(syncedAt);
		List<Notice> warnings = new ArrayList<>();

		List<SqlParameterSource> inserts = new ArrayList<>();
		List<SqlParameterSource> erpOwned = new ArrayList<>();
		List<SqlParameterSource> registered = new ArrayList<>();
		for (ErpCustomer customer : customers) {
			MapSqlParameterSource params = params(customer, channels, now);
			Existing current = existing.get(customer.erpCode());
			if (current == null) {
				inserts.add(params);
			}
			else if (current.registrationId() == null) {
				erpOwned.add(params);
			}
			else {
				registered.add(params);
				List<Change> changes = changes(customer, current);
				if (!changes.isEmpty() && !current.pendingChange() && !current.syncDeclined()) {
					jdbc.update("""
							insert into customers.erp_change (customer_id, change_type, changes, business_registration_id,
							  created_at)
							values (:customerId, 'data_update', cast(:changes as jsonb), :registrationId, :now)""",
							new MapSqlParameterSource("customerId", current.customerId())
								.addValue("changes", json.writeValueAsString(changes))
								.addValue("registrationId", current.registrationId())
								.addValue("now", now));
					warnings.add(new Notice(customer.rowNumber(),
							changes.getFirst().field().equals("address") ? "Dirección" : "Latitud",
							"El ERP trae otra dirección o ubicación que la del registro del cliente: no se cambió y quedó en Cambios para el ERP."));
				}
			}
		}
		jdbc.batchUpdate("""
				insert into customers.customer (erp_code, business_name, tax_id, agency_id, municipality_id, zone, address,
				  latitude, longitude, sales_channel_id, is_active, deactivated_at, synced_at, created_at, updated_at)
				values (:erpCode, :businessName, :taxId, :agencyId, :municipalityId, :zone, :address, :latitude,
				  :longitude, :channelId, :active, case when :active then null else cast(:now as timestamptz) end, :now,
				  :now, :now)""", inserts.toArray(SqlParameterSource[]::new));
		jdbc.batchUpdate("""
				update customers.customer set business_name = :businessName, tax_id = :taxId, agency_id = :agencyId,
				  municipality_id = :municipalityId, zone = :zone, address = :address, latitude = :latitude,
				  longitude = :longitude, sales_channel_id = :channelId, is_active = :active,
				  deactivated_at = case when :active then null else coalesce(deactivated_at, :now) end,
				  synced_at = :now, updated_at = :now, version = version + 1
				where erp_code = :erpCode""", erpOwned.toArray(SqlParameterSource[]::new));
		// Con registro aprobado: la dirección, el barrio y la ubicación los manda la plataforma
		jdbc.batchUpdate("""
				update customers.customer set business_name = :businessName, tax_id = :taxId, agency_id = :agencyId,
				  municipality_id = :municipalityId, sales_channel_id = :channelId, is_active = :active,
				  deactivated_at = case when :active then null else coalesce(deactivated_at, :now) end,
				  synced_at = :now, updated_at = :now, version = version + 1
				where erp_code = :erpCode""", registered.toArray(SqlParameterSource[]::new));

		long missing = Objects.requireNonNullElse(jdbc.queryForObject(
				"select count(*) from customers.customer where not (erp_code = any(cast(:codes as text[])))",
				new MapSqlParameterSource("codes", codes(customers)), Long.class), 0L);
		if (missing > 0) {
			warnings.addFirst(new Notice(null, null, missing + (missing == 1 ? " cliente" : " clientes")
					+ " de la plataforma no vienen en el reporte: no se desactivaron."));
		}
		return new LoadResult(customers.size(), warnings);
	}

	/** Los canales del reporte; los nuevos se crean con su nombre. */
	private Map<String, Short> channels(List<ErpCustomer> customers) {
		Map<String, String> names = new LinkedHashMap<>();
		customers.stream().map(ErpCustomer::channel).filter(Objects::nonNull)
			.forEach(name -> names.putIfAbsent(channelCode(name), name));
		names.remove("");
		Map<String, Short> ids = new HashMap<>();
		if (names.isEmpty()) {
			return ids;
		}
		jdbc.batchUpdate("""
				insert into customers.sales_channel (code, name) values (:code, :name) on conflict (code) do nothing""",
				names.entrySet().stream()
					.map(entry -> new MapSqlParameterSource("code", entry.getKey()).addValue("name", entry.getValue()))
					.toArray(SqlParameterSource[]::new));
		jdbc.query("select sales_channel_id, code from customers.sales_channel where code in (:codes)",
				new MapSqlParameterSource("codes", names.keySet()),
				row -> {
					ids.put(row.getString("code"), row.getShort("sales_channel_id"));
				});
		return ids;
	}

	private Map<String, Existing> existing(List<ErpCustomer> customers) {
		Map<String, Existing> existing = new HashMap<>();
		jdbc.query("""
				select c.customer_id, c.erp_code, c.address, c.latitude, c.longitude, r.business_registration_id,
				       coalesce(r.erp_sync_declined, false) as sync_declined,
				       exists (select 1 from customers.erp_change e
				               where e.customer_id = c.customer_id and e.change_type = 'data_update'
				                 and e.exported_at is null) as pending
				from customers.customer c
				left join lateral (
				  select b.business_registration_id, b.erp_sync_declined from customers.business_registration_branch b
				  join customers.business_registration g using (business_registration_id)
				  where b.customer_id = c.customer_id and g.status = 'approved' limit 1) r on true
				where c.erp_code = any(cast(:codes as text[]))""", new MapSqlParameterSource("codes", codes(customers)),
				row -> {
					existing.put(row.getString("erp_code"),
							new Existing(row.getObject("customer_id", UUID.class), row.getString("address"),
									row.getBigDecimal("latitude"), row.getBigDecimal("longitude"),
									row.getObject("business_registration_id", UUID.class), row.getBoolean("pending"),
									row.getBoolean("sync_declined")));
				});
		return existing;
	}

	/** Lo que el ERP tiene distinto a lo que dio el cliente en su registro: dirección y ubicación. */
	static List<Change> changes(ErpCustomer erp, Existing platform) {
		List<Change> changes = new ArrayList<>();
		if (platform.address() != null && !sameText(erp.address(), platform.address())) {
			changes.add(new Change("address", erp.address(), platform.address()));
		}
		if (platform.latitude() != null && !(sameCoordinate(erp.latitude(), platform.latitude())
				&& sameCoordinate(erp.longitude(), platform.longitude()))) {
			changes.add(new Change("latitude", plain(erp.latitude()), plain(platform.latitude())));
			changes.add(new Change("longitude", plain(erp.longitude()), plain(platform.longitude())));
		}
		return changes;
	}

	private static MapSqlParameterSource params(ErpCustomer customer, Map<String, Short> channels, Timestamp now) {
		return new MapSqlParameterSource("erpCode", customer.erpCode())
			.addValue("businessName", customer.businessName())
			.addValue("taxId", customer.taxId())
			.addValue("agencyId", customer.agencyId())
			.addValue("municipalityId", customer.municipalityId())
			.addValue("zone", customer.zone())
			.addValue("address", customer.address())
			.addValue("latitude", customer.latitude())
			.addValue("longitude", customer.longitude())
			.addValue("channelId", customer.channel() == null ? null : channels.get(channelCode(customer.channel())))
			.addValue("active", customer.active())
			.addValue("now", now);
	}

	private static String[] codes(List<ErpCustomer> customers) {
		Set<String> codes = new LinkedHashSet<>();
		customers.forEach(customer -> codes.add(customer.erpCode()));
		return codes.toArray(String[]::new);
	}

	/** "Tienda de Barrio" → "tienda_de_barrio", hasta 30 caracteres. */
	static String channelCode(String name) {
		String plain = MARKS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
		String code = NOT_CODE.matcher(plain.toLowerCase(Locale.ROOT)).replaceAll("_").replaceAll("^_+|_+$", "");
		return code.length() > 30 ? code.substring(0, 30).replaceAll("_+$", "") : code;
	}

	private static boolean sameText(String a, String b) {
		return Objects.equals(normalize(a), normalize(b));
	}

	private static String normalize(String value) {
		return value == null ? null : SPACES.matcher(value.strip()).replaceAll(" ").toLowerCase(Locale.ROOT);
	}

	/** Con 4 decimales, unos 11 metros. */
	private static boolean sameCoordinate(BigDecimal a, BigDecimal b) {
		if (a == null || b == null) {
			return a == b;
		}
		return a.setScale(4, RoundingMode.HALF_UP).compareTo(b.setScale(4, RoundingMode.HALF_UP)) == 0;
	}

	private static String plain(BigDecimal value) {
		return value == null ? null : value.stripTrailingZeros().toPlainString();
	}

}
