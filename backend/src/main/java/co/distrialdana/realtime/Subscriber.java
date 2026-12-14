package co.distrialdana.realtime;

import java.util.Set;
import java.util.UUID;

/** Quién pide suscribirse, con los roles de su token. */
public record Subscriber(UUID userId, Set<String> roles) {

	private static final String CUSTOMER = "customer";

	public Subscriber {
		roles = Set.copyOf(roles);
	}

	/** Cualquier rol que no sea el de cliente, como en el catálogo REST. */
	public boolean isStaff() {
		return roles.stream().anyMatch(role -> !CUSTOMER.equals(role));
	}

}
