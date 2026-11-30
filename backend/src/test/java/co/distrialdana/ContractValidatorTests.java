package co.distrialdana;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** TD-002: el validador de respuestas entiende los contratos de OpenAPI 3.1, con sus referencias a _common.yaml. */
class ContractValidatorTests {

	@TempDir
	static Path dir;

	private static ContractValidator validator;

	@BeforeAll
	static void contracts() throws IOException {
		Files.writeString(dir.resolve("_common.yaml"), """
				openapi: 3.1.0
				info: { title: común, version: '1' }
				paths: {}
				components:
				  schemas:
				    Timestamp: { type: string, format: date-time }
				    Problem:
				      type: object
				      required: [type, title, status, code]
				      properties:
				        type: { type: string }
				        title: { type: string }
				        status: { type: integer }
				        code: { type: string }
				    CursorInfo:
				      type: object
				      properties:
				        nextCursor: { type: [string, 'null'] }
				  responses:
				    NotFound:
				      description: No existe.
				      content:
				        application/problem+json:
				          schema: { $ref: '#/components/schemas/Problem' }
				""");
		Files.writeString(dir.resolve("01-demo.yaml"), """
				openapi: 3.1.0
				info: { title: demo, version: '1' }
				paths:
				  /things/mine:
				    get:
				      responses:
				        '200':
				          description: Literal, gana a la plantilla.
				          content:
				            application/json:
				              schema: { type: object, required: [mine], properties: { mine: { type: boolean } } }
				  /things/{thingId}:
				    get:
				      responses:
				        '200':
				          description: Una cosa.
				          content:
				            application/json:
				              schema:
				                type: object
				                required: [thingId, name]
				                properties:
				                  thingId: { type: integer }
				                  name: { type: [string, 'null'] }
				                  lockedUntil:
				                    oneOf:
				                      - $ref: '_common.yaml#/components/schemas/Timestamp'
				                      - type: 'null'
				        '404': { $ref: '_common.yaml#/components/responses/NotFound' }
				    delete:
				      responses:
				        '204': { description: Borrada. }
				  /things:
				    get:
				      responses:
				        '200':
				          description: Página.
				          content:
				            application/json:
				              schema:
				                allOf:
				                  - $ref: '_common.yaml#/components/schemas/CursorInfo'
				                  - type: object
				                    required: [items]
				                    properties: { items: { type: array, items: { type: integer } } }
				""");
		validator = new ContractValidator(dir.resolve("01-demo.yaml"), "/api/v1/demo");
	}

	private String check(String method, String uri, int status, String contentType, String body) {
		return validator.check(method, uri, status, contentType, body).orElse(null);
	}

	@Test
	void aResponseThatFollowsTheContractPasses() {
		assertThat(check("GET", "/api/v1/demo/things/7", 200, "application/json",
				"{\"thingId\":7,\"name\":\"x\",\"lockedUntil\":\"2026-11-28T10:00:00Z\"}"))
			.isNull();
		assertThat(check("GET", "/api/v1/demo/things/7", 200, "application/json",
				"{\"thingId\":7,\"name\":null,\"lockedUntil\":null}"))
			.isNull();
	}

	@Test
	void aNullableTypeStillChecksTheType() {
		// Lo que el validador de Atlassian dejaba pasar: type [string, 'null'] con un número
		assertThat(check("GET", "/api/v1/demo/things/7", 200, "application/json", "{\"thingId\":7,\"name\":5}"))
			.contains("/name");
	}

	@Test
	void oneOfWithNullAcceptsBothAndRejectsTheRest() {
		assertThat(check("GET", "/api/v1/demo/things/7", 200, "application/json",
				"{\"thingId\":7,\"name\":\"x\",\"lockedUntil\":7}"))
			.contains("/lockedUntil");
	}

	@Test
	void allOfCombinesThePartsWithoutRejectingTheOtherProperties() {
		assertThat(check("GET", "/api/v1/demo/things", 200, "application/json", "{\"items\":[1,2],\"nextCursor\":null}"))
			.isNull();
		assertThat(check("GET", "/api/v1/demo/things", 200, "application/json", "{\"nextCursor\":\"abc\"}"))
			.contains("items");
	}

	@Test
	void missingRequiredFieldsAreReported() {
		assertThat(check("GET", "/api/v1/demo/things/7", 200, "application/json", "{\"thingId\":7}")).contains("name");
	}

	@Test
	void responsesFromCommonAreFollowed() {
		assertThat(check("GET", "/api/v1/demo/things/7", 404, "application/problem+json",
				"{\"type\":\"t\",\"title\":\"No existe\",\"status\":404,\"code\":\"not_found\"}"))
			.isNull();
		assertThat(check("GET", "/api/v1/demo/things/7", 404, "application/problem+json", "{\"title\":\"No existe\"}"))
			.contains("code");
	}

	@Test
	void aLiteralPathWinsOverATemplate() {
		assertThat(check("GET", "/api/v1/demo/things/mine", 200, "application/json", "{\"mine\":true}")).isNull();
	}

	@Test
	void aStatusOrRouteOutsideTheContractFails() {
		assertThat(check("GET", "/api/v1/demo/things/7", 409, "application/json", "{}")).contains("409");
		assertThat(check("PUT", "/api/v1/demo/things/7", 200, "application/json", "{}")).contains("PUT");
		assertThat(check("GET", "/api/v1/demo/nothing", 200, "application/json", "{}")).contains("/nothing");
	}

	@Test
	void aBodyWhereTheContractHasNoneFails() {
		assertThat(check("DELETE", "/api/v1/demo/things/7", 204, null, "")).isNull();
		assertThat(check("DELETE", "/api/v1/demo/things/7", 204, "application/json", "{\"x\":1}")).contains("cuerpo");
	}

	@Test
	void aMediaTypeOutsideTheContractFails() {
		assertThat(check("GET", "/api/v1/demo/things/7", 200, "text/plain", "hola")).contains("text/plain");
	}

}
