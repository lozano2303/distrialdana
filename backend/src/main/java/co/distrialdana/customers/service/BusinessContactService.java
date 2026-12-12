package co.distrialdana.customers.service;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.persistence.ErpChange;
import co.distrialdana.customers.persistence.ErpChangeRepository;
import co.distrialdana.customers.persistence.ErpChangeType;
import co.distrialdana.customers.persistence.RegistrationStatus;
import co.distrialdana.customers.service.RegistrationReviewService.Change;
import co.distrialdana.customers.service.RegistrationViews.MyRegistrationView;
import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * El cliente cambia el teléfono y el correo de su negocio aprobado (HU-CUS-005 CA2). No pasa por revisión: queda en el
 * registro y en los clientes de todas sus sucursales, y cada cliente lleva su línea en la lista para el ERP.
 */
@Service
public class BusinessContactService {

	/** Los cambios de un negocio aprobado por cuenta: alcanza para corregir, no para llenar la lista de cartera. */
	static final RateLimit PER_USER = new RateLimit("business-change-user", 10, Duration.ofHours(1));

	private final NamedParameterJdbcTemplate jdbc;

	private final BusinessRegistrationService registrations;

	private final ErpChangeRepository erpChanges;

	private final RateLimiter limiter;

	private final AuditTrail audit;

	private final JsonMapper json;

	private final Clock clock;

	BusinessContactService(NamedParameterJdbcTemplate jdbc, BusinessRegistrationService registrations,
			ErpChangeRepository erpChanges, RateLimiter limiter, AuditTrail audit, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.registrations = registrations;
		this.erpChanges = erpChanges;
		this.limiter = limiter;
		this.audit = audit;
		this.json = json;
		this.clock = clock;
	}

	private record Registration(UUID id, String status, String phone, String email) {
	}

	private record LinkedCustomer(UUID id, String phone, String email) {
	}

	@Transactional
	public MyRegistrationView update(UUID userId, String newPhone, String newEmail, InetAddress ip) {
		limiter.check(PER_USER, userId.toString());
		String phone = newPhone.strip();
		String email = newEmail.strip();
		Registration registration = lock(userId);
		if (!RegistrationStatus.approved.name().equals(registration.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "registration_not_approved", "Tu negocio no está aprobado",
					"Podrás cambiar el teléfono y el correo cuando aprobemos tu negocio.");
		}
		if (!phone.equals(registration.phone()) || !email.equals(registration.email())) {
			apply(registration, phone, email);
			audit.record(userId, "customers", "business_registration.update_contact", "business_registration",
					registration.id().toString(),
					json.writeValueAsString(Map.of("phone", registration.phone(), "email", registration.email())),
					json.writeValueAsString(Map.of("phone", phone, "email", email)), ip);
		}
		return registrations.mine(userId);
	}

	/** Con la fila bloqueada: dos cambios a la vez van uno detrás del otro, y no se cruzan con un retiro. */
	private Registration lock(UUID userId) {
		return jdbc.query("""
				select business_registration_id, status::text as status, phone, email
				from customers.business_registration where app_user_id = :userId
				order by created_at desc limit 1 for update""", new MapSqlParameterSource("userId", userId),
				(rs, n) -> new Registration(rs.getObject("business_registration_id", UUID.class),
						rs.getString("status"), rs.getString("phone"), rs.getString("email")))
			.stream()
			.findFirst()
			.orElseThrow(BusinessRegistrationService::notRegistered);
	}

	private void apply(Registration registration, String phone, String email) {
		MapSqlParameterSource params = new MapSqlParameterSource("id", registration.id()).addValue("phone", phone)
			.addValue("email", email)
			.addValue("now", Timestamp.from(clock.instant()));
		// La versión cambia: quien revisaba el registro no puede guardar encima los datos de antes
		jdbc.update("""
				update customers.business_registration
				set phone = :phone, email = :email, updated_at = :now, version = version + 1
				where business_registration_id = :id""", params);
		List<LinkedCustomer> customers = jdbc.query("""
				select c.customer_id, c.phone, c.email from customers.customer c
				where c.customer_id in (select b.customer_id from customers.business_registration_branch b
				                        where b.business_registration_id = :id)
				order by c.customer_id for update""", params,
				(rs, n) -> new LinkedCustomer(rs.getObject("customer_id", UUID.class), rs.getString("phone"),
						rs.getString("email")));
		jdbc.update("""
				update customers.customer set phone = :phone, email = :email, updated_at = :now, version = version + 1
				where customer_id in (select b.customer_id from customers.business_registration_branch b
				                      where b.business_registration_id = :id)""", params);
		for (LinkedCustomer customer : customers) {
			List<Change> changes = new ArrayList<>();
			RegistrationReviewService.contactChanges(changes, customer.phone(), customer.email(), phone, email);
			if (!changes.isEmpty()) {
				erpChanges.save(new ErpChange(customer.id(), ErpChangeType.data_update,
						json.writeValueAsString(changes), registration.id()));
			}
		}
	}

}
