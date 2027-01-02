package co.distrialdana.customers;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.service.BusinessCustomers;
import co.distrialdana.locations.Municipalities;

/**
 * Lo que catalog y quotes pueden saber de la cuenta de un cliente: sus sucursales, la agencia que atiende cada una y si
 * puede reservar (12-ux-ui/cart.md). Nada más del ERP sale por aquí.
 */
@Service
public class CustomerAccounts {

	/** Por qué una sucursal no puede reservar. */
	public enum Block {

		/** El administrador la deshabilitó (HU-CUS-007). */
		DISABLED,
		/** Está inactiva en el ERP. */
		INACTIVE,
		/** El negocio tiene las reservas suspendidas, en todas sus sucursales (HU-CUS-003). */
		SUSPENDED

	}

	/** Una sucursal aprobada; {@code customerId} es su cliente del ERP. Sin {@code block}, puede reservar. */
	public record Branch(UUID customerId, int agencyId, String address, String municipalityName,
			Optional<Block> block) {

		public boolean canReserve() {
			return block.isEmpty();
		}

	}

	/** Cómo se llama una sucursal, para mostrarla en lo que ya se pidió. */
	public record BranchName(UUID customerId, String businessName, String address, String municipalityName) {
	}

	private final NamedParameterJdbcTemplate jdbc;

	private final Municipalities municipalities;

	CustomerAccounts(NamedParameterJdbcTemplate jdbc, Municipalities municipalities) {
		this.jdbc = jdbc;
		this.municipalities = municipalities;
	}

	/** Las sucursales de la cuenta, en el orden en que las registró. Vacío si su negocio no está aprobado. */
	@Transactional(readOnly = true)
	public List<Branch> branches(UUID userId) {
		record Row(UUID customerId, int agencyId, String address, int municipalityId, Optional<Block> block) {
		}
		List<Row> rows = jdbc.query("""
				select c.customer_id, c.agency_id, b.address, b.municipality_id,
				       case when b.disabled_at is not null then 'DISABLED'
				            when not c.is_active then 'INACTIVE'
				            when\s""" + BusinessCustomers.suspended("c.customer_id") + """
				                 then 'SUSPENDED'
				       end as block
				from customers.business_registration r
				join customers.business_registration_branch b using (business_registration_id)
				join customers.customer c on c.customer_id = b.customer_id
				where r.app_user_id = :userId and r.status = 'approved'
				order by b.business_registration_branch_id""", new MapSqlParameterSource("userId", userId),
				(rs, n) -> new Row(rs.getObject("customer_id", UUID.class), rs.getInt("agency_id"),
						rs.getString("address"), rs.getInt("municipality_id"),
						Optional.ofNullable(rs.getString("block")).map(Block::valueOf)));
		Map<Integer, String> names = municipalities.names(rows.stream().map(Row::municipalityId).toList());
		return rows.stream()
			.map(row -> new Branch(row.customerId(), row.agencyId(), row.address(),
					names.getOrDefault(row.municipalityId(), ""), row.block()))
			.toList();
	}

	/**
	 * Los nombres de esas sucursales de la cuenta, aunque después las deshabiliten o se retire el registro: una
	 * cotización vieja sigue diciendo para cuál fue.
	 */
	@Transactional(readOnly = true)
	public Map<UUID, BranchName> branchNames(UUID userId, Set<UUID> customerIds) {
		if (customerIds.isEmpty()) {
			return Map.of();
		}
		record Row(UUID customerId, String businessName, String address, int municipalityId) {
		}
		List<Row> rows = jdbc.query("""
				select distinct on (b.customer_id) b.customer_id, r.business_name, b.address, b.municipality_id
				from customers.business_registration r
				join customers.business_registration_branch b using (business_registration_id)
				where r.app_user_id = :userId and b.customer_id in (:ids)
				order by b.customer_id, (r.status = 'approved') desc, b.business_registration_branch_id desc""",
				new MapSqlParameterSource("userId", userId).addValue("ids", customerIds),
				(rs, n) -> new Row(rs.getObject("customer_id", UUID.class), rs.getString("business_name"),
						rs.getString("address"), rs.getInt("municipality_id")));
		Map<Integer, String> names = municipalities.names(rows.stream().map(Row::municipalityId).toList());
		return rows.stream()
			.collect(Collectors.toMap(Row::customerId, row -> new BranchName(row.customerId(), row.businessName(),
					row.address(), names.getOrDefault(row.municipalityId(), ""))));
	}

	/** Si esa agencia atiende alguna de sus sucursales habilitadas y activas. */
	@Transactional(readOnly = true)
	public boolean isServedBy(UUID userId, int agencyId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				select exists (
				  select 1 from customers.business_registration r
				  join customers.business_registration_branch b using (business_registration_id)
				  join customers.customer c on c.customer_id = b.customer_id
				  where r.app_user_id = :userId and r.status = 'approved' and b.disabled_at is null and c.is_active
				    and c.agency_id = :agencyId)""",
				new MapSqlParameterSource("userId", userId).addValue("agencyId", agencyId), Boolean.class));
	}

}
