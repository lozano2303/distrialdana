package co.distrialdana.catalog.api;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.catalog.service.CatalogService;
import co.distrialdana.customers.CustomerAccounts;
import co.distrialdana.realtime.RealtimeDestination;
import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;
import co.distrialdana.realtime.Subscriber;

/**
 * Las cajas de una presentación en una agencia, en vivo (07-api/realtime.md, {@code stock_changed}). Quién las puede ver
 * es la misma regla de {@code agencyId} en el catálogo REST. Las cajas se consultan al recibir el aviso, y solo de lo que
 * alguien está mirando.
 */
@Component
@Profile("realtime")
class LiveStock implements RealtimeRoute, RealtimeDestination {

	static final String TYPE = "stock_changed";

	/** Con el id completo, así que un comodín del intermediario no pasa. */
	private static final Pattern DESTINATION = Pattern
		.compile("/topic/catalog/agencies/(\\d{1,9})/presentations/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}/stock");

	private final CatalogService catalog;

	private final CustomerAccounts accounts;

	LiveStock(CatalogService catalog, CustomerAccounts accounts) {
		this.catalog = catalog;
		this.accounts = accounts;
	}

	@Override
	public boolean accepts(String destination, Subscriber subscriber) {
		Matcher matcher = DESTINATION.matcher(destination);
		return matcher.matches() && (subscriber.isStaff()
				|| accounts.isServedBy(subscriber.userId(), Integer.parseInt(matcher.group(1))));
	}

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
		int agencyId = Integer.parseInt(ids.get("agencyId"));
		Set<UUID> watched = Arrays.stream(ids.get("presentationIds").split(","))
			.map(UUID::fromString)
			.filter(id -> messenger.isWatched(destination(agencyId, id)))
			.collect(Collectors.toSet());
		catalog.availableBoxes(agencyId, watched)
			.forEach((id, boxes) -> messenger.toTopic(destination(agencyId, id), TYPE,
					Map.of("agencyId", agencyId, "presentationId", id, "availableBoxes", boxes)));
	}

	private static String destination(int agencyId, UUID presentationId) {
		return "/topic/catalog/agencies/" + agencyId + "/presentations/" + presentationId + "/stock";
	}

}
