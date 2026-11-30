package co.distrialdana;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.Dialects;

import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * TD-002: revisa una respuesta contra el contrato OpenAPI 3.1 de su módulo. Busca la operación por ruta y método, la
 * respuesta por status (siguiendo los $ref a _common.yaml) y valida el cuerpo con JSON Schema 2020-12.
 *
 * <p>
 * Devuelve el problema en español, o vacío si la respuesta cumple el contrato.
 */
final class ContractValidator {

	private static final YAMLMapper YAML = YAMLMapper.builder().build();

	/** Los contratos son archivos locales: el registro los lee del disco en vez de descargarlos. */
	private static final SchemaRegistry SCHEMAS = SchemaRegistry.withDialect(Dialects.getOpenApi31(),
			builder -> builder.schemas(ContractValidator::readLocal));

	private static String readLocal(String iri) {
		if (!iri.startsWith("file:")) {
			return null;
		}
		try {
			return Files.readString(Path.of(URI.create(iri)));
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static final Map<Path, JsonNode> DOCUMENTS = new ConcurrentHashMap<>();

	private static final Map<String, Schema> COMPILED = new ConcurrentHashMap<>();

	private final Path contract;

	private final String basePath;

	/** Las plantillas de ruta del contrato, primero las que tienen menos variables: /users/me gana a /users/{id}. */
	private final List<PathTemplate> templates;

	ContractValidator(Path contract, String basePath) {
		this.contract = contract.toAbsolutePath().normalize();
		this.basePath = basePath;
		List<PathTemplate> found = new ArrayList<>();
		document(this.contract).path("paths").properties().forEach(e -> found.add(PathTemplate.of(e.getKey())));
		found.sort(Comparator.comparingInt(PathTemplate::variables).thenComparing(PathTemplate::template));
		this.templates = List.copyOf(found);
	}

	/** TD-003: las operaciones del contrato como "GET /api/v1/x/{}", con las variables sin nombre. */
	Set<String> operations() {
		Set<String> operations = new TreeSet<>();
		document(contract).path("paths").properties().forEach(path -> path.getValue().propertyNames().forEach(verb -> {
			if (HTTP_METHODS.contains(verb)) {
				operations.add(verb.toUpperCase(Locale.ROOT) + " " + normalize(basePath + path.getKey()));
			}
		}));
		return operations;
	}

	private static final Set<String> HTTP_METHODS = Set.of("get", "put", "post", "delete", "patch", "head", "options");

	/** /users/{userId} y /users/{id} son la misma ruta. */
	static String normalize(String path) {
		return path.replaceAll("\\{[^}/]+}", "{}");
	}

	Optional<String> check(String method, String uri, int status, String contentType, String body) {
		String path = uri.substring(basePath.length());
		String verb = method.toLowerCase(Locale.ROOT);
		Optional<PathTemplate> template = templates.stream().filter(t -> t.matches(path)).findFirst();
		if (template.isEmpty()) {
			return problem("la ruta " + path + " no está en el contrato");
		}
		String pathPointer = "/paths/" + escape(template.get().template());
		JsonNode operation = document(contract).at(pathPointer + "/" + verb);
		if (operation.isMissingNode()) {
			return problem(method + " " + template.get().template() + " no está en el contrato");
		}

		String code = String.valueOf(status);
		Located response = new Located(contract, pathPointer + "/" + verb + "/responses/" + code);
		if (response.node().isMissingNode()) {
			response = new Located(contract, pathPointer + "/" + verb + "/responses/" + code.charAt(0) + "XX");
		}
		if (response.node().isMissingNode()) {
			response = new Located(contract, pathPointer + "/" + verb + "/responses/default");
		}
		if (response.node().isMissingNode()) {
			return problem(method + " " + template.get().template() + " no declara la respuesta " + status);
		}
		response = response.followRefs();

		JsonNode content = response.node().path("content");
		boolean hasBody = body != null && !body.isEmpty();
		if (content.isMissingNode() || content.isEmpty()) {
			return hasBody ? problem(method + " " + template.get().template() + " " + status
					+ " no lleva cuerpo en el contrato, pero la respuesta sí") : Optional.empty();
		}
		if (!hasBody) {
			return problem(method + " " + template.get().template() + " " + status
					+ " lleva cuerpo en el contrato, pero la respuesta no");
		}
		String mediaType = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
		String declared = content.has(mediaType) ? mediaType : content.has("*/*") ? "*/*" : null;
		if (declared == null) {
			return problem(method + " " + template.get().template() + " " + status + " responde " + mediaType
					+ "; el contrato dice " + String.join(", ", content.propertyNames()));
		}
		if (!declared.contains("json")) {
			return Optional.empty();
		}
		String location = response.file().toUri() + "#" + response.pointer() + "/content/" + escape(declared)
				+ "/schema";
		List<Error> errors = COMPILED.computeIfAbsent(location, l -> SCHEMAS.getSchema(SchemaLocation.of(l)))
			.validate(body, InputFormat.JSON);
		if (errors.isEmpty()) {
			return Optional.empty();
		}
		return problem(method + " " + template.get().template() + " " + status + " no cumple el contrato:\n  "
				+ errors.stream().map(Error::toString).collect(Collectors.joining("\n  ")) + "\nCuerpo: " + body);
	}

	private static Optional<String> problem(String message) {
		return Optional.of(message);
	}

	private static JsonNode document(Path file) {
		return DOCUMENTS.computeIfAbsent(file, f -> YAML.readTree(f.toFile()));
	}

	/** Escapa un segmento para un JSON Pointer: ~ es ~0 y / es ~1. */
	private static String escape(String segment) {
		return segment.replace("~", "~0").replace("/", "~1");
	}

	/** Un nodo con el archivo y el puntero donde vive, para seguir sus $ref. */
	private record Located(Path file, String pointer) {

		JsonNode node() {
			return document(file).at(pointer);
		}

		Located followRefs() {
			Located current = this;
			for (int hops = 0; hops < 10; hops++) {
				JsonNode ref = current.node().get("$ref");
				if (ref == null) {
					return current;
				}
				String[] parts = ref.asString().split("#", 2);
				Path file = parts[0].isEmpty() ? current.file() : current.file().resolveSibling(parts[0]).normalize();
				current = new Located(file, parts.length > 1 ? parts[1] : "");
			}
			throw new IllegalStateException("Demasiados $ref seguidos desde " + pointer);
		}

	}

	private record PathTemplate(String template, Pattern pattern, int variables) {

		static PathTemplate of(String template) {
			String regex = Pattern.quote(template).replaceAll("\\{[^}/]+}", "\\\\E[^/]+\\\\Q");
			return new PathTemplate(template, Pattern.compile(regex), (int) template.chars().filter(c -> c == '{').count());
		}

		boolean matches(String path) {
			return pattern.matcher(path).matches();
		}

	}

}
