package co.distrialdana.quotes.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import co.distrialdana.quotes.domain.CartRuleBroken.Rule;

/**
 * El carrito de una cuenta (HU-QUO-001): lo que quiere pedir para una sucursal. Guarda lo que el cliente pidió; lo que
 * tiene apartado lo sabe el catálogo.
 */
public final class Cart {

	private final UUID cartId;

	private UUID customerId;

	private final Map<UUID, Integer> items;

	private final long version;

	/** @param customerId la sucursal escogida, o null si no ha escogido */
	public Cart(UUID cartId, UUID customerId, Map<UUID, Integer> items, long version) {
		this.cartId = cartId;
		this.customerId = customerId;
		this.items = new LinkedHashMap<>(items);
		this.version = version;
	}

	public UUID cartId() {
		return cartId;
	}

	public UUID customerId() {
		return customerId;
	}

	/** Las cajas que quiere de cada presentación, en el orden en que las agregó. */
	public Map<UUID, Integer> items() {
		return Collections.unmodifiableMap(items);
	}

	public long version() {
		return version;
	}

	public boolean isEmpty() {
		return items.isEmpty();
	}

	/**
	 * La sucursal para la que es el carrito: la que escogió, si sigue siendo de la cuenta; si no ha escogido, la única
	 * que puede reservar. Con varias, ninguna: la escoge el cliente.
	 */
	public Optional<Branch> branch(List<Branch> branches) {
		if (customerId != null) {
			Optional<Branch> chosen = branches.stream()
				.filter(branch -> branch.customerId().equals(customerId))
				.findFirst();
			if (chosen.isPresent()) {
				return chosen;
			}
		}
		List<Branch> open = branches.stream().filter(Branch::canReserve).toList();
		return open.size() == 1 ? Optional.of(open.getFirst()) : Optional.empty();
	}

	public void choose(Branch branch) {
		customerId = branch.customerId();
	}

	/** Deja la presentación en ese total de cajas. */
	public void put(UUID presentationId, int boxes, CartLimits limits) {
		if (boxes > limits.maxBoxes()) {
			throw new CartRuleBroken(Rule.BOX_LIMIT);
		}
		if (!items.containsKey(presentationId) && items.size() >= limits.maxProducts()) {
			throw new CartRuleBroken(Rule.TOO_MANY_PRODUCTS);
		}
		items.put(presentationId, boxes);
	}

	public void remove(UUID presentationId) {
		if (items.remove(presentationId) == null) {
			throw new CartRuleBroken(Rule.NOT_IN_CART);
		}
	}

	public void clear() {
		items.clear();
	}

	/**
	 * Deja cada presentación en las cajas que se pudieron apartar y dice cuáles cambiaron. La que quedó en cero conserva
	 * las que pedía, para volver a intentarlo cuando haya.
	 */
	public List<Adjustment> adjustTo(Map<UUID, Integer> granted) {
		List<Adjustment> adjustments = new ArrayList<>();
		items.replaceAll((presentationId, wanted) -> {
			int boxes = granted.getOrDefault(presentationId, wanted);
			if (boxes >= wanted) {
				return wanted;
			}
			adjustments.add(new Adjustment(presentationId, wanted, boxes));
			return boxes == 0 ? wanted : boxes;
		});
		return List.copyOf(adjustments);
	}

}
