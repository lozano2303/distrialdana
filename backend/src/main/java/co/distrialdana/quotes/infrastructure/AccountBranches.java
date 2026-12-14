package co.distrialdana.quotes.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.customers.CustomerAccounts;
import co.distrialdana.quotes.application.CustomerBranches;
import co.distrialdana.quotes.domain.Branch;

/** Las sucursales, desde customers. */
@Component
class AccountBranches implements CustomerBranches {

	private final CustomerAccounts accounts;

	AccountBranches(CustomerAccounts accounts) {
		this.accounts = accounts;
	}

	@Override
	public List<Branch> of(UUID userId) {
		return accounts.branches(userId)
			.stream()
			.map(branch -> new Branch(branch.customerId(), branch.agencyId(), branch.address(),
					branch.municipalityName(), branch.block().map(block -> switch (block) {
						case DISABLED -> Branch.Block.DISABLED;
						case INACTIVE -> Branch.Block.INACTIVE;
						case SUSPENDED -> Branch.Block.SUSPENDED;
					})))
			.toList();
	}

}
