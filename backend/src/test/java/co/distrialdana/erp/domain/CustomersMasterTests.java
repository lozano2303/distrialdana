package co.distrialdana.erp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import co.distrialdana.erp.domain.CustomersMaster.Lookups;
import co.distrialdana.erp.domain.Reading.Rejected;
import co.distrialdana.erp.domain.Reading.Translated;

/** HU-ERP-001: el maestro de clientes del ERP traducido a clientes de la plataforma (06-data/erp-reports.md). */
class CustomersMasterTests {

	/** Las columnas como las exporta el ERP, con algunas de más y en otro orden. Todo ficticio. */
	private static final List<String> HEADERS = List.of("Razón Social", "Código", "Nombre Común", "Identificación",
			"Agencia", "Ciudad", "Departamento", "Dirección", "Barrio", "Latitud", "Longitud", "Canal", "Estado",
			"Teléfono");

	private static final Lookups LOOKUPS = new Lookups(Map.of("agencia norte", 1, "agencia sur", 2),
			Map.of(new Place("villa ficticia", "huila"), 41001));

	private static List<String> row(String code, String name, String agency, String city, String latitude,
			String longitude, String state) {
		return Arrays.asList("Comercial Inventada SAS", code, name, "900000001", agency, city, "HUILA",
				"Calle Falsa 1 # 2-3", "Centro", latitude, longitude, "Tienda de Barrio", state, "3000000000");
	}

	private static Sheet sheet(List<List<String>> rows) {
		List<SheetRow> sheetRows = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			sheetRows.add(new SheetRow(i + 2, rows.get(i)));
		}
		return new Sheet(HEADERS, sheetRows);
	}

	@Test
	void aGoodRowBecomesACustomer() {
		Sheet sheet = sheet(List.of(row("C-1", "Tienda La Inventada", "AGENCIA NORTE", "Villa Fícticia", "2.9273",
				"-75.2819", "Activo")));

		Translated result = (Translated) CustomersMaster.read(sheet, LOOKUPS);

		assertThat(result.rowsRead()).isEqualTo(1);
		assertThat(result.issues()).isEmpty();
		CustomerRecord customer = result.records().getFirst();
		assertThat(customer.rowNumber()).isEqualTo(2);
		assertThat(customer.erpCode()).isEqualTo("C-1");
		assertThat(customer.businessName()).isEqualTo("Tienda La Inventada");
		assertThat(customer.taxId()).isEqualTo("900000001");
		assertThat(customer.agencyId()).isEqualTo(1);
		assertThat(customer.municipalityId()).isEqualTo(41001);
		assertThat(customer.address()).isEqualTo("Calle Falsa 1 # 2-3");
		assertThat(customer.zone()).isEqualTo("Centro");
		assertThat(customer.latitude()).isEqualByComparingTo(new BigDecimal("2.9273"));
		assertThat(customer.longitude()).isEqualByComparingTo(new BigDecimal("-75.2819"));
		assertThat(customer.channel()).isEqualTo("Tienda de Barrio");
		assertThat(customer.active()).isTrue();
	}

	@Test
	void aReportWithoutTheColumnsIsRejected() {
		Sheet sheet = new Sheet(List.of("Código", "Nombre Común", "Teléfono"), List.of());

		Rejected result = (Rejected) CustomersMaster.read(sheet, LOOKUPS);

		assertThat(result.reason()).startsWith("Faltan columnas: ")
			.contains("Agencia", "Estado", "Latitud")
			.doesNotContain("Código", "Nombre Común");
	}

	@Test
	void aReportWithoutRowsIsRejected() {
		assertThat(CustomersMaster.read(sheet(List.of()), LOOKUPS)).isInstanceOf(Rejected.class);
	}

	@Test
	void headersAreRecognizedWithoutAccentsOrCase() {
		List<String> headers = HEADERS.stream().map(h -> "  " + h.toUpperCase().replace("Ó", "O") + " ").toList();
		Sheet sheet = new Sheet(headers, List.of(new SheetRow(2, row("C-1", "Tienda", "Agencia Norte",
				"Villa Ficticia", "2.9", "-75.2", "ACTIVO"))));

		assertThat(CustomersMaster.read(sheet, LOOKUPS)).isInstanceOf(Translated.class);
	}

	@Test
	void badRowsAreLeftOutWithAnError() {
		Sheet sheet = sheet(List.of(row("", "Sin código", "Agencia Norte", "Villa Ficticia", "2.9", "-75.2", "Activo"),
				row("C-2", " ", "Agencia Norte", "Villa Ficticia", "2.9", "-75.2", "Activo"),
				row("C-3", "Agencia rara", "Agencia Oeste", "Villa Ficticia", "2.9", "-75.2", "Activo"),
				row("C-4", "Estado raro", "Agencia Norte", "Villa Ficticia", "2.9", "-75.2", "Suspendido"),
				row("C-5", "Primera", "Agencia Sur", "Villa Ficticia", "2.9", "-75.2", "Inactivo"),
				row("C-5", "Repetida", "Agencia Sur", "Villa Ficticia", "2.9", "-75.2", "Activo"),
				row("C-".repeat(20), "Código largo", "Agencia Sur", "Villa Ficticia", "2.9", "-75.2", "Activo")));

		Translated result = (Translated) CustomersMaster.read(sheet, LOOKUPS);

		assertThat(result.rowsRead()).isEqualTo(7);
		assertThat(result.records()).extracting(CustomerRecord::erpCode).containsExactly("C-5");
		assertThat(result.records().getFirst().active()).isFalse();
		assertThat(result.issues()).allMatch(issue -> issue.severity() == IssueSeverity.error);
		assertThat(result.issues()).extracting(Issue::rowNumber).containsExactly(2, 3, 4, 5, 7, 8);
		assertThat(result.issues()).extracting(Issue::field)
			.containsExactly("Código", "Nombre Común", "Agencia", "Estado", "Código", "Código");
		// El detalle nunca copia los datos de la fila
		assertThat(result.issues()).noneMatch(issue -> issue.detail().contains("Agencia Oeste")
				|| issue.detail().contains("Suspendido") || issue.detail().contains("Repetida"));
	}

	@Test
	void doubtfulDataIsLoadedWithAWarning() {
		Sheet sheet = sheet(List.of(
				Arrays.asList("x", "C-1", "Sin documento", "", "Agencia Norte", "Pueblo Inventado", "Huila", "", "",
						"0", "0", "", "Activo", ""),
				row("C-2", "Fuera de Colombia", "Agencia Norte", "Villa Ficticia", "40.4", "-3.7", "Activo"),
				row("C-3", "Sin ubicación", "Agencia Norte", "Villa Ficticia", "", null, "A"),
				row("C-4", "Con coma", "Agencia Norte", "Villa Ficticia", "2,9273", "-75,2819", "activo"),
				row("C-5", "No es número", "Agencia Norte", "Villa Ficticia", "norte", "-75.2", "Activo")));

		Translated result = (Translated) CustomersMaster.read(sheet, LOOKUPS);

		assertThat(result.records()).hasSize(5);
		CustomerRecord first = result.records().getFirst();
		assertThat(first.taxId()).isNull();
		assertThat(first.municipalityId()).isNull();
		assertThat(first.address()).isNull();
		assertThat(first.channel()).isNull();
		assertThat(first.latitude()).isNull();
		assertThat(result.records().get(1).latitude()).isNull();
		assertThat(result.records().get(3).latitude()).isEqualByComparingTo(new BigDecimal("2.9273"));
		assertThat(result.records().get(4).longitude()).isNull();
		assertThat(result.issues()).allMatch(issue -> issue.severity() == IssueSeverity.warning);
		assertThat(result.issues()).extracting(Issue::rowNumber, Issue::field)
			.containsExactly(org.assertj.core.groups.Tuple.tuple(2, "Identificación"),
					org.assertj.core.groups.Tuple.tuple(2, "Ciudad"), org.assertj.core.groups.Tuple.tuple(2, "Latitud"),
					org.assertj.core.groups.Tuple.tuple(3, "Latitud"), org.assertj.core.groups.Tuple.tuple(4, "Latitud"),
					org.assertj.core.groups.Tuple.tuple(6, "Latitud"));
	}

	@Test
	void longTextsAreCutWithAWarning() {
		List<String> long1 = row("C-1", "N".repeat(200), "Agencia Norte", "Villa Ficticia", "2.9", "-75.2", "Activo");
		long1.set(7, "D".repeat(250));

		Translated result = (Translated) CustomersMaster.read(sheet(List.of(long1)), LOOKUPS);

		assertThat(result.records().getFirst().businessName()).hasSize(150);
		assertThat(result.records().getFirst().address()).hasSize(200);
		assertThat(result.issues()).extracting(Issue::field).containsExactly("Nombre Común", "Dirección");
	}

	@Test
	void theNamesToLookUpComeFromTheRows() {
		Sheet sheet = sheet(List.of(row("C-1", "Uno", "Agencia Norte", "Villa Ficticia", "2.9", "-75.2", "Activo"),
				row("C-2", "Dos", "AGENCIA NORTE ", "VILLA FICTICIA", "2.9", "-75.2", "Activo"),
				row("C-3", "Tres", "Agencia Sur", "", "2.9", "-75.2", "Activo")));

		assertThat(CustomersMaster.agencyNames(sheet)).containsExactlyInAnyOrder("agencia norte", "agencia sur");
		assertThat(CustomersMaster.places(sheet)).containsExactly(new Place("villa ficticia", "huila"));
		assertThat(CustomersMaster.agencyNames(new Sheet(List.of("Otra"), sheet.rows()))).isEmpty();
	}

	@Test
	void theStatusSaysIfThereWereIssues() {
		assertThat(ImportStatus.finished(0, 0)).isEqualTo(ImportStatus.completed);
		assertThat(ImportStatus.finished(1, 0)).isEqualTo(ImportStatus.completed_with_issues);
		assertThat(ImportStatus.finished(0, 1)).isEqualTo(ImportStatus.completed_with_issues);
		assertThat(ImportStatus.rejected.isFinal()).isTrue();
		assertThat(ImportStatus.processing.isFinal()).isFalse();
		assertThat(ReportType.customers_master.isAvailable()).isTrue();
		assertThat(ReportType.stock.isAvailable()).isFalse();
	}

	@Test
	void textIsComparedWithoutAccentsCaseOrSpaces() {
		assertThat(Text.key("  Bogotá,   D.C. ")).isEqualTo("bogota, d.c.");
		assertThat(Text.key(null)).isEmpty();
		assertThat(Text.clean("  a  ")).isEqualTo("a");
		assertThat(Text.clean("   ")).isNull();
	}

}
