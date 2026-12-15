package co.distrialdana.quotes.infrastructure;

import java.util.HashSet;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.locations.AgencyStaff;
import co.distrialdana.quotes.application.Advisors;
import co.distrialdana.security.Accounts;

/** Los asesores, desde locations y security. */
@Component
class StaffAdvisors implements Advisors {

	private final AgencyStaff agencyStaff;

	private final Accounts accounts;

	StaffAdvisors(AgencyStaff agencyStaff, Accounts accounts) {
		this.agencyStaff = agencyStaff;
		this.accounts = accounts;
	}

	@Override
	public OptionalInt agencyOf(UUID userId) {
		Integer agency = agencyStaff.agencyOf(Set.of(userId)).get(userId);
		return agency == null ? OptionalInt.empty() : OptionalInt.of(agency);
	}

	@Override
	public Set<UUID> watchingRequestsOf(int agencyId) {
		Set<UUID> advisors = accounts.staffWithAnyRole(Set.of("sales_advisor"));
		Map<UUID, Integer> assigned = agencyStaff.agencyOf(advisors);
		Set<UUID> watching = new HashSet<>(accounts.staffWithAnyRole(Set.of("admin")));
		advisors.stream()
			.filter(advisor -> assigned.getOrDefault(advisor, agencyId) == agencyId)
			.forEach(watching::add);
		return watching;
	}

	@Override
	public String firstName(UUID userId) {
		return accounts.contactOf(userId).map(Accounts.Contact::firstName).orElse("");
	}

}
