package co.distrialdana.merchandising.infrastructure;

import java.text.Collator;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.locations.AgencyStaff;
import co.distrialdana.merchandising.application.Merchandisers;
import co.distrialdana.security.Accounts;
import co.distrialdana.security.Accounts.StaffMember;

/** Los mercaderistas, desde security y locations. */
@Component
class StaffMerchandisers implements Merchandisers {

	private static final String ROLE = "merchandiser";

	private final Accounts accounts;

	private final AgencyStaff agencyStaff;

	StaffMerchandisers(Accounts accounts, AgencyStaff agencyStaff) {
		this.accounts = accounts;
		this.agencyStaff = agencyStaff;
	}

	@Override
	public List<Merchandiser> active() {
		Collator spanish = Collator.getInstance(Locale.of("es", "CO"));
		return read(accounts.staffWithAnyRole(Set.of(ROLE))).stream()
			.sorted(Comparator.comparing(Merchandiser::name, spanish).thenComparing(Merchandiser::userId))
			.toList();
	}

	@Override
	public Optional<Merchandiser> find(UUID userId) {
		return read(Set.of(userId)).stream().findFirst();
	}

	@Override
	public Optional<String> nameOf(UUID userId) {
		return Optional.ofNullable(accounts.names(Set.of(userId)).get(userId));
	}

	private List<Merchandiser> read(Collection<UUID> userIds) {
		List<StaffMember> staff = accounts.staff(userIds)
			.stream()
			.filter(member -> member.roles().contains(ROLE))
			.toList();
		Map<UUID, Integer> agencies = agencyStaff.agencyOf(staff.stream().map(StaffMember::userId).toList());
		return staff.stream()
			.map(member -> new Merchandiser(member.userId(), member.name() == null ? member.email() : member.name(),
					agencies.get(member.userId())))
			.toList();
	}

}
