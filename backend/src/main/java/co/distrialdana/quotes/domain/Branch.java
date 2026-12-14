package co.distrialdana.quotes.domain;

import java.util.Optional;
import java.util.UUID;

/** Una sucursal de la cuenta y la agencia que la atiende: de ella salen las cajas. Sin {@code block}, puede reservar. */
public record Branch(UUID customerId, int agencyId, String address, String municipalityName, Optional<Block> block) {

	/** Por qué no puede reservar. */
	public enum Block {

		DISABLED, INACTIVE, SUSPENDED

	}

	public boolean canReserve() {
		return block.isEmpty();
	}

}
