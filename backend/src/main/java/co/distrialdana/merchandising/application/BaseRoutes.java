package co.distrialdana.merchandising.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.merchandising.application.Merchandisers.Merchandiser;
import co.distrialdana.merchandising.application.RouteCustomers.CustomerPage;
import co.distrialdana.merchandising.application.RouteCustomers.RouteCustomer;
import co.distrialdana.merchandising.application.RouteStore.StoredRoute;
import co.distrialdana.merchandising.domain.BaseRoute;
import co.distrialdana.merchandising.domain.BaseRoute.Slot;
import co.distrialdana.merchandising.domain.MerchandisingSettings;
import co.distrialdana.merchandising.domain.RouteDay;
import co.distrialdana.merchandising.domain.Workday;
import co.distrialdana.platform.ApiException;

/** Armar la ruta base de cada mercaderista (HU-MER-001, 12-ux-ui/marketing-routes.md). */
@Service
@PrimaryPort
public class BaseRoutes {

	private final Merchandisers merchandisers;

	private final RouteStore routes;

	private final RouteCustomers customers;

	private final SettingsStore settings;

	private final Clock clock;

	BaseRoutes(Merchandisers merchandisers, RouteStore routes, RouteCustomers customers, SettingsStore settings,
			Clock clock) {
		this.merchandisers = merchandisers;
		this.routes = routes;
		this.customers = customers;
		this.settings = settings;
		this.clock = clock;
	}

	/** Un mercaderista en la lista de rutas. {@code inactiveCustomers} son clientes distintos. */
	public record Summary(Merchandiser merchandiser, BaseRoute route, int inactiveCustomers) {
	}

	/**
	 * La ruta con todo lo que necesita quien la edita.
	 *
	 * @param updatedAt null si nunca se ha guardado, como {@code updatedByName}
	 * @param days solo los días con bloques, en orden
	 */
	public record RouteView(Merchandiser merchandiser, Instant updatedAt, String updatedByName, List<Workday> workdays,
			Map<Slot, RouteDay> days, Map<UUID, RouteCustomer> customers, String tag) {

		public RouteView {
			workdays = List.copyOf(workdays);
			days = Collections.unmodifiableMap(new TreeMap<>(days));
			customers = Map.copyOf(customers);
		}

	}

	/** Un cliente para agregar y los mercaderistas que ya lo tienen. */
	public record Option(RouteCustomer customer, List<Merchandiser> inRoutesOf) {

		public Option {
			inRoutesOf = List.copyOf(inRoutesOf);
		}

	}

	public record OptionPage(List<Option> items, long total) {

		public OptionPage {
			items = List.copyOf(items);
		}

	}

	/** Por nombre. Sin {@code agencyId} salen todos, también los que no tienen agencia. */
	@Transactional(readOnly = true)
	public List<Summary> list(Integer agencyId) {
		List<Merchandiser> active = merchandisers.active()
			.stream()
			.filter(merchandiser -> agencyId == null || agencyId.equals(merchandiser.agencyId()))
			.toList();
		Map<UUID, BaseRoute> saved = routes.findAll(active.stream().map(Merchandiser::userId).toList());
		Set<UUID> visited = saved.values()
			.stream()
			.flatMap(route -> route.customers().stream())
			.collect(Collectors.toSet());
		Set<UUID> unavailable = unavailable(customers.find(visited));
		return active.stream().map(merchandiser -> {
			BaseRoute route = saved.getOrDefault(merchandiser.userId(), BaseRoute.EMPTY);
			return new Summary(merchandiser, route,
					(int) route.customers().stream().filter(unavailable::contains).count());
		}).toList();
	}

	@Transactional(readOnly = true)
	public RouteView get(UUID merchandiserId) {
		return view(require(merchandiserId), routes.find(merchandiserId));
	}

	/**
	 * Reemplaza la ruta completa. Los clientes que ya estaban se conservan aunque hoy no se puedan visitar; agregar uno así
	 * es un 422.
	 */
	@Transactional
	public RouteView save(UUID merchandiserId, BaseRoute wanted, String ifMatch, UUID editorId) {
		Merchandiser merchandiser = require(merchandiserId);
		StoredRoute current = routes.lock(merchandiserId);
		Versions.require(ifMatch, current.version(), "La ruta");
		Set<UUID> added = new HashSet<>(wanted.customers());
		added.removeAll(current.route().customers());
		requireVisitable(added);
		routes.save(merchandiserId, wanted, editorId, clock.instant());
		return view(merchandiser, routes.find(merchandiserId));
	}

	@Transactional(readOnly = true)
	public OptionPage searchCustomers(String query, Integer municipalityId, int page, int size) {
		CustomerPage found = customers.search(query, municipalityId, page, size);
		Map<UUID, Set<UUID>> owners = routes
			.ownersByCustomer(found.items().stream().map(RouteCustomer::customerId).toList());
		List<Merchandiser> active = owners.isEmpty() ? List.of() : merchandisers.active();
		return new OptionPage(found.items().stream().map(customer -> {
			Set<UUID> ownerIds = owners.getOrDefault(customer.customerId(), Set.of());
			return new Option(customer,
					active.stream().filter(merchandiser -> ownerIds.contains(merchandiser.userId())).toList());
		}).toList(), found.total());
	}

	private Merchandiser require(UUID merchandiserId) {
		return merchandisers.find(merchandiserId)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "merchandiser_not_found",
					"No encontramos el mercaderista", "La cuenta no existe o ya no es un mercaderista activo."));
	}

	private void requireVisitable(Set<UUID> added) {
		Map<UUID, RouteCustomer> found = customers.find(added);
		if (!found.keySet().containsAll(added)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "customer_not_found", "No encontramos un cliente",
					"Uno de los clientes de la ruta no existe.");
		}
		found.values().stream().filter(customer -> !customer.canBeVisited()).findFirst().ifPresent(customer -> {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "inactive_customer",
					"Ese cliente no se puede agregar",
					customer.businessName() + " está inactivo o tiene la sucursal deshabilitada.");
		});
	}

	private RouteView view(Merchandiser merchandiser, StoredRoute stored) {
		MerchandisingSettings current = settings.get().settings();
		Map<UUID, RouteCustomer> visited = customers.find(stored.route().customers());
		Set<UUID> unavailable = unavailable(visited);
		Map<Slot, RouteDay> days = stored.route()
			.days()
			.entrySet()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, day -> RouteDay.of(day.getValue(),
					current.workday(day.getKey().dayOfWeek()), unavailable)));
		String editor = stored.updatedBy() == null ? null : merchandisers.nameOf(stored.updatedBy()).orElse(null);
		return new RouteView(merchandiser, stored.updatedAt(), editor, current.workdays(), days, visited,
				Versions.tag(stored.version()));
	}

	private static Set<UUID> unavailable(Map<UUID, RouteCustomer> customers) {
		return customers.values()
			.stream()
			.filter(customer -> !customer.canBeVisited())
			.map(RouteCustomer::customerId)
			.collect(Collectors.toSet());
	}

}
