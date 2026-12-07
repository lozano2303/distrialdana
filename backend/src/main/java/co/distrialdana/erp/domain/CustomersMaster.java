package co.distrialdana.erp.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import co.distrialdana.erp.domain.Reading.Rejected;
import co.distrialdana.erp.domain.Reading.Translated;

/**
 * El maestro de clientes del ERP (customers_master). Qué columnas se leen, a dónde van y qué pasa si vienen mal está en
 * 06-data/erp-reports.md. Las columnas se reconocen por su nombre sin tildes ni mayúsculas; las de más se ignoran.
 */
public final class CustomersMaster {

	static final String CODE = "Código";

	static final String NAME = "Nombre Común";

	static final String TAX_ID = "Identificación";

	static final String AGENCY = "Agencia";

	static final String CITY = "Ciudad";

	static final String DEPARTMENT = "Departamento";

	static final String ADDRESS = "Dirección";

	static final String NEIGHBORHOOD = "Barrio";

	static final String LATITUDE = "Latitud";

	static final String LONGITUDE = "Longitud";

	static final String CHANNEL = "Canal";

	static final String STATUS = "Estado";

	/** Las columnas obligatorias, en el orden en que se nombran si faltan. */
	static final List<String> COLUMNS = List.of(CODE, NAME, TAX_ID, AGENCY, CITY, DEPARTMENT, ADDRESS, NEIGHBORHOOD,
			LATITUDE, LONGITUDE, CHANNEL, STATUS);

	private static final Set<String> ACTIVE = Set.of("activo", "activa", "a", "si", "1", "true");

	private static final Set<String> INACTIVE = Set.of("inactivo", "inactiva", "i", "no", "0", "false");

	/** Colombia con San Andrés, de sobra: lo que cae fuera es un error del ERP. */
	private static final BigDecimal MIN_LATITUDE = new BigDecimal("-4.3");

	private static final BigDecimal MAX_LATITUDE = new BigDecimal("13.6");

	private static final BigDecimal MIN_LONGITUDE = new BigDecimal("-82");

	private static final BigDecimal MAX_LONGITUDE = new BigDecimal("-66.8");

	private CustomersMaster() {
	}

	/** Las agencias y los municipios de la plataforma, por su nombre en minúsculas y sin tildes. */
	public record Lookups(Map<String, Integer> agencies, Map<Place, Integer> municipalities) {

		public Lookups {
			agencies = Map.copyOf(agencies);
			municipalities = Map.copyOf(municipalities);
		}

	}

	/** Los nombres de agencia que trae el reporte, para buscarlos en locations. */
	public static Set<String> agencyNames(Sheet sheet) {
		Set<String> names = new LinkedHashSet<>();
		Optional<Integer> agency = Optional.ofNullable(columns(sheet).get(Text.key(AGENCY)));
		agency.ifPresent(column -> sheet.rows().forEach(row -> {
			String name = Text.key(row.cell(column));
			if (!name.isEmpty()) {
				names.add(name);
			}
		}));
		return names;
	}

	/** Los municipios que trae el reporte (ciudad y departamento), para buscarlos en locations. */
	public static Set<Place> places(Sheet sheet) {
		Set<Place> places = new LinkedHashSet<>();
		Map<String, Integer> columns = columns(sheet);
		Integer city = columns.get(Text.key(CITY));
		Integer department = columns.get(Text.key(DEPARTMENT));
		if (city != null && department != null) {
			sheet.rows().forEach(row -> place(row, city, department).ifPresent(places::add));
		}
		return places;
	}

	/** Revisa los encabezados y traduce cada fila. Un reporte sin las columnas o sin filas se rechaza completo. */
	public static Reading read(Sheet sheet, Lookups lookups) {
		Map<String, Integer> columns = columns(sheet);
		List<String> missing = COLUMNS.stream().filter(column -> !columns.containsKey(Text.key(column))).toList();
		if (!missing.isEmpty()) {
			return new Rejected("Faltan columnas: " + String.join(", ", missing)
					+ ". Revisa que sea el maestro de clientes del ERP.");
		}
		if (sheet.rows().isEmpty()) {
			return new Rejected("El reporte no tiene filas.");
		}
		List<CustomerRecord> records = new ArrayList<>();
		List<Issue> issues = new ArrayList<>();
		Set<String> codes = new HashSet<>();
		for (SheetRow row : sheet.rows()) {
			translate(new Cells(row, columns), lookups, codes, issues).ifPresent(records::add);
		}
		return new Translated(sheet.rows().size(), records, issues);
	}

	private static Optional<CustomerRecord> translate(Cells row, Lookups lookups, Set<String> codes,
			List<Issue> issues) {
		int number = row.number();
		String code = Text.clean(row.get(CODE));
		if (code == null) {
			issues.add(Issue.error(number, CODE, "La fila no tiene código de cliente."));
			return Optional.empty();
		}
		if (code.length() > 30) {
			issues.add(Issue.error(number, CODE, "El código tiene más de 30 caracteres."));
			return Optional.empty();
		}
		if (!codes.add(code)) {
			issues.add(Issue.error(number, CODE, "El código se repite en el reporte: se cargó la primera fila."));
			return Optional.empty();
		}
		String name = Text.clean(row.get(NAME));
		if (name == null) {
			issues.add(Issue.error(number, NAME, "La fila no tiene el nombre del negocio."));
			return Optional.empty();
		}
		Integer agencyId = lookups.agencies().get(Text.key(row.get(AGENCY)));
		if (agencyId == null) {
			issues.add(Issue.error(number, AGENCY, "No hay una agencia con ese nombre en la plataforma."));
			return Optional.empty();
		}
		String status = Text.key(row.get(STATUS));
		if (!ACTIVE.contains(status) && !INACTIVE.contains(status)) {
			issues.add(Issue.error(number, STATUS, "El estado no es activo ni inactivo."));
			return Optional.empty();
		}

		List<Issue> warnings = new ArrayList<>();
		String businessName = cut(name, 150, number, NAME, warnings);
		String taxId = Text.clean(row.get(TAX_ID));
		if (taxId == null) {
			warnings.add(Issue.warning(number, TAX_ID, "La fila no tiene documento: se cargó sin él."));
		}
		else if (taxId.length() > 20) {
			warnings.add(Issue.warning(number, TAX_ID, "El documento tiene más de 20 caracteres: se cargó sin él."));
			taxId = null;
		}
		Integer municipalityId = place(row.row(), row.column(CITY), row.column(DEPARTMENT))
			.map(lookups.municipalities()::get)
			.orElse(null);
		if (municipalityId == null) {
			warnings.add(Issue.warning(number, CITY, "No se encontró el municipio: se cargó sin él."));
		}
		String address = cut(Text.clean(row.get(ADDRESS)), 200, number, ADDRESS, warnings);
		String zone = cut(Text.clean(row.get(NEIGHBORHOOD)), 60, number, NEIGHBORHOOD, warnings);
		String channel = cut(Text.clean(row.get(CHANNEL)), 60, number, CHANNEL, warnings);
		BigDecimal latitude = number(row.get(LATITUDE));
		BigDecimal longitude = number(row.get(LONGITUDE));
		if (!inColombia(latitude, longitude)) {
			warnings.add(Issue.warning(number, LATITUDE,
					"La ubicación viene vacía, en cero o fuera de Colombia: se cargó sin ella."));
			latitude = null;
			longitude = null;
		}
		issues.addAll(warnings);
		return Optional.of(new CustomerRecord(number, code, businessName, taxId, agencyId, municipalityId, address,
				zone, latitude, longitude, channel, ACTIVE.contains(status)));
	}

	private static Map<String, Integer> columns(Sheet sheet) {
		Map<String, Integer> columns = new HashMap<>();
		for (int i = 0; i < sheet.headers().size(); i++) {
			columns.putIfAbsent(Text.key(sheet.headers().get(i)), i);
		}
		return columns;
	}

	private static Optional<Place> place(SheetRow row, int city, int department) {
		String municipality = Text.key(row.cell(city));
		return municipality.isEmpty() ? Optional.empty()
				: Optional.of(new Place(municipality, Text.key(row.cell(department))));
	}

	private static String cut(String value, int max, int number, String field, List<Issue> warnings) {
		if (value == null || value.length() <= max) {
			return value;
		}
		warnings.add(Issue.warning(number, field, "Tiene más de " + max + " caracteres: se cargó recortado."));
		return value.substring(0, max).strip();
	}

	private static BigDecimal number(String value) {
		String clean = Text.clean(value);
		if (clean == null) {
			return null;
		}
		try {
			return new BigDecimal(clean.replace(',', '.')).setScale(6, RoundingMode.HALF_UP);
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	private static boolean inColombia(BigDecimal latitude, BigDecimal longitude) {
		return latitude != null && longitude != null && latitude.compareTo(MIN_LATITUDE) >= 0
				&& latitude.compareTo(MAX_LATITUDE) <= 0 && longitude.compareTo(MIN_LONGITUDE) >= 0
				&& longitude.compareTo(MAX_LONGITUDE) <= 0;
	}

	/** Las celdas de una fila por el nombre de su columna. */
	private record Cells(SheetRow row, Map<String, Integer> columns) {

		int number() {
			return row.number();
		}

		int column(String name) {
			return columns.get(Text.key(name));
		}

		String get(String name) {
			return row.cell(column(name));
		}

	}

}
