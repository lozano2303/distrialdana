package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.Customer;
import co.distrialdana.customers.persistence.CustomerRepository;
import co.distrialdana.customers.persistence.ErpChangeType;
import co.distrialdana.customers.service.ErpChangeLog.Change;
import co.distrialdana.customers.service.ReviewViews.BranchView;
import co.distrialdana.customers.service.ReviewViews.CustomerView;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.platform.ApiException;

/**
 * Une una sucursal con su cliente del ERP, al aprobar un registro o una sucursal nueva (HU-CUS-002 y HU-CUS-005). Los
 * datos del cliente mandan en dirección, barrio, teléfono, correo y ubicación; lo que cambió pasa a la lista para el
 * ERP. El código, el estado y la agencia siguen siendo del ERP.
 */
@Component
class CustomerLinker {

	private final CustomerRepository customers;

	private final ErpChangeLog erpChanges;

	private final NamedParameterJdbcTemplate jdbc;

	private final Municipalities municipalities;

	CustomerLinker(CustomerRepository customers, ErpChangeLog erpChanges, NamedParameterJdbcTemplate jdbc,
			Municipalities municipalities) {
		this.customers = customers;
		this.erpChanges = erpChanges;
		this.jdbc = jdbc;
		this.municipalities = municipalities;
	}

	/** Lo que la plataforma compara de un cliente del ERP. */
	record ErpCustomer(CustomerView view, String phone, String email) {
	}

	/** Un cliente que ya está en el ERP: lo que cambió pasa a la lista para el ERP y aquí manda el registro. */
	Customer existing(BusinessRegistration registration, BranchView branch, UUID customerId) {
		Customer customer = customers.findById(customerId)
			.orElseThrow(() -> unprocessable("unknown_customer", "Ese cliente no existe",
					"No hay un cliente del ERP con ese identificador."));
		if (customerHasOtherAccount(customerId, registration.getId())) {
			throw new ApiException(HttpStatus.CONFLICT, "customer_has_account", "Ese cliente ya tiene cuenta",
					"El cliente del ERP ya está unido a otra cuenta aprobada.");
		}
		List<Change> changes = changes(registration, branch, customer.getAddress(), customer.getZone(),
				customer.getPhone(), customer.getEmail(), customer.getLatitude(), customer.getLongitude());
		if (!changes.isEmpty()) {
			erpChanges.add(customerId, ErpChangeType.data_update, changes, registration.getId());
			customer.updateContact(branch.address(),
					branch.neighborhood() != null ? branch.neighborhood() : customer.getZone(),
					registration.getPhone(), registration.getEmail(),
					branch.latitude() != null ? branch.latitude() : customer.getLatitude(),
					branch.longitude() != null ? branch.longitude() : customer.getLongitude());
		}
		return customer;
	}

	/** Un cliente que cartera acaba de crear en el ERP: entra con los datos del registro y va completo a la lista. */
	Customer created(BusinessRegistration registration, BranchView branch, String erpCode) {
		if (customers.existsByErpCode(erpCode)) {
			throw new ApiException(HttpStatus.CONFLICT, "erp_code_taken", "Ese código ya existe",
					"Ya hay un cliente con el código " + erpCode + ".");
		}
		Integer agencyId = municipalities.agencies(List.of(branch.municipalityId())).get(branch.municipalityId());
		if (agencyId == null) {
			throw unprocessable("municipality_not_covered", "Ninguna agencia atiende ese municipio",
					"Asigna el municipio a una agencia antes de aprobar el cliente nuevo.");
		}
		Customer customer = customers.save(new Customer(erpCode, registration.getBusinessName(),
				registration.getTaxId(), registration.getEmail(), registration.getPhone(), agencyId.shortValue(),
				(short) branch.municipalityId(), branch.address(), branch.neighborhood(), branch.latitude(),
				branch.longitude()));
		List<Change> changes = new ArrayList<>();
		changes.add(new Change("erpCode", null, erpCode));
		changes.add(new Change("documentType", null, registration.getDocumentType()));
		changes.add(new Change("taxId", null, registration.getTaxId()));
		changes.add(new Change("legalName", null, registration.getLegalName()));
		changes.add(new Change("businessName", null, registration.getBusinessName()));
		changes.add(new Change("phone", null, registration.getPhone()));
		changes.add(new Change("email", null, registration.getEmail()));
		changes.add(new Change("address", null, branch.address()));
		changes.add(new Change("neighborhood", null, branch.neighborhood()));
		changes.add(new Change("municipalityId", null, String.valueOf(branch.municipalityId())));
		changes.add(new Change("latitude", null, plain(branch.latitude())));
		changes.add(new Change("longitude", null, plain(branch.longitude())));
		erpChanges.add(customer.getId(), ErpChangeType.new_customer, changes, registration.getId());
		return customer;
	}

	boolean customerHasOtherAccount(UUID customerId, UUID registrationId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				select exists (select 1 from customers.business_registration_branch b
				               join customers.business_registration r using (business_registration_id)
				               where b.customer_id = :customerId and r.status = 'approved'
				                 and r.business_registration_id <> :id)""",
				new MapSqlParameterSource("customerId", customerId).addValue("id", registrationId), Boolean.class));
	}

	/** Los clientes del ERP con ese documento, los activos primero. */
	List<ErpCustomer> erpCustomers(String taxId) {
		return jdbc.query("""
				select c.customer_id, c.erp_code, c.business_name, c.tax_id, c.agency_id, c.municipality_id, c.zone,
				       c.address, c.latitude, c.longitude, s.code as sales_channel, c.is_active, c.synced_at,
				       c.phone, c.email,
				       (select count(*) from customers.customer_incident i
				        where i.customer_id = c.customer_id and i.incident_type = 'delivery_rejection') as rejections,
				       (select count(*) from customers.customer_incident i
				        where i.customer_id = c.customer_id and i.incident_type = 'false_order') as false_orders,
				       exists (select 1 from customers.customer_reservation_suspension x
				               where x.customer_id = c.customer_id and x.lifted_at is null) as suspended
				from customers.customer c
				left join customers.sales_channel s using (sales_channel_id)
				where customers.document_key(c.tax_id) = customers.document_key(:taxId)
				order by c.is_active desc, c.erp_code""", new MapSqlParameterSource("taxId", taxId),
				(rs, n) -> new ErpCustomer(customerView(rs), rs.getString("phone"), rs.getString("email")));
	}

	private static CustomerView customerView(ResultSet rs) throws SQLException {
		var synced = rs.getTimestamp("synced_at");
		return new CustomerView(rs.getObject("customer_id", UUID.class), rs.getString("erp_code"),
				rs.getString("business_name"), rs.getString("tax_id"), rs.getInt("agency_id"),
				rs.getObject("municipality_id", Integer.class), rs.getString("zone"), rs.getString("address"),
				rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"), rs.getString("sales_channel"),
				rs.getBoolean("is_active"), rs.getInt("rejections"), rs.getInt("false_orders"),
				rs.getBoolean("suspended"), synced == null ? null : synced.toInstant());
	}

	/**
	 * La coincidencia que la plataforma ya escoge: el cliente activo del mismo municipio con la misma dirección; si no,
	 * el único de ese municipio; si no, el único con ese documento. Si hay dudas, ninguno: escoge el revisor.
	 */
	static ErpCustomer suggest(BranchView branch, List<ErpCustomer> erp) {
		List<ErpCustomer> sameMunicipality = erp.stream()
			.filter(customer -> Objects.equals(customer.view().municipalityId(), branch.municipalityId()))
			.toList();
		List<ErpCustomer> sameAddress = sameMunicipality.stream()
			.filter(customer -> sameText(customer.view().address(), branch.address()))
			.toList();
		if (sameAddress.size() == 1) {
			return sameAddress.getFirst();
		}
		if (sameMunicipality.size() == 1) {
			return sameMunicipality.getFirst();
		}
		return erp.size() == 1 ? erp.getFirst() : null;
	}

	static List<Change> changes(BusinessRegistration registration, BranchView branch, ErpCustomer customer) {
		return changes(registration, branch, customer.view().address(), customer.view().zone(), customer.phone(),
				customer.email(), customer.view().latitude(), customer.view().longitude());
	}

	/** Lo que manda el registro y es distinto en el ERP: dirección, barrio, teléfono, correo y ubicación. */
	private static List<Change> changes(BusinessRegistration registration, BranchView branch,
			String address, String zone, String phone, String email, BigDecimal latitude, BigDecimal longitude) {
		List<Change> changes = new ArrayList<>();
		if (!sameText(address, branch.address())) {
			changes.add(new Change("address", address, branch.address()));
		}
		// El barrio es opcional: sin él, se queda el del ERP
		if (branch.neighborhood() != null && !sameText(zone, branch.neighborhood())) {
			changes.add(new Change("neighborhood", zone, branch.neighborhood()));
		}
		contactChanges(changes, phone, email, registration.getPhone(), registration.getEmail());
		if (branch.latitude() != null && !sameNumber(latitude, branch.latitude())) {
			changes.add(new Change("latitude", plain(latitude), plain(branch.latitude())));
		}
		if (branch.longitude() != null && !sameNumber(longitude, branch.longitude())) {
			changes.add(new Change("longitude", plain(longitude), plain(branch.longitude())));
		}
		return changes;
	}

	/** El teléfono se compara por sus dígitos y el correo sin mayúsculas: escribirlos distinto no es un cambio. */
	static void contactChanges(List<Change> changes, String phone, String email, String newPhone, String newEmail) {
		if (!Objects.equals(digits(phone), digits(newPhone))) {
			changes.add(new Change("phone", phone, newPhone));
		}
		if (!sameText(email, newEmail)) {
			changes.add(new Change("email", email, newEmail));
		}
	}

	static boolean sameText(String a, String b) {
		return Objects.equals(normalize(a), normalize(b));
	}

	private static String normalize(String value) {
		return value == null ? null : value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	private static String digits(String value) {
		return value == null ? null : value.replaceAll("\\D", "");
	}

	static boolean sameNumber(BigDecimal a, BigDecimal b) {
		return a != null && b != null && a.compareTo(b) == 0;
	}

	static String plain(BigDecimal value) {
		return value == null ? null : value.stripTrailingZeros().toPlainString();
	}

	static ApiException unprocessable(String code, String title, String detail) {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, code, title, detail);
	}

}
