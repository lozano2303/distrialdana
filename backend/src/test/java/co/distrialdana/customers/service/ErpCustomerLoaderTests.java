package co.distrialdana.customers.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import co.distrialdana.customers.ErpCustomers.ErpCustomer;
import co.distrialdana.customers.service.ErpCustomerLoader.Change;
import co.distrialdana.customers.service.ErpCustomerLoader.Existing;

/** Qué cuenta como distinto entre el ERP y el registro del cliente (06-data/erp-reports.md, "La plataforma como fuente"). */
class ErpCustomerLoaderTests {

	private static final UUID CUSTOMER = UUID.fromString("0190a000-0000-7000-8000-000000000c01");

	private static final UUID REGISTRATION = UUID.fromString("0190a000-0000-7000-8000-000000000a01");

	private static ErpCustomer erp(String address, String latitude, String longitude) {
		return new ErpCustomer(2, "C-1", "Tienda La Esquina", null, 1, null, address, null,
				latitude == null ? null : new BigDecimal(latitude), longitude == null ? null : new BigDecimal(longitude),
				null, true);
	}

	private static Existing platform(String address, String latitude, String longitude) {
		return new Existing(CUSTOMER, address, latitude == null ? null : new BigDecimal(latitude),
				longitude == null ? null : new BigDecimal(longitude), REGISTRATION, false, false);
	}

	@Test
	void mayusculas_y_espacios_no_cuentan_como_otra_direccion() {
		assertThat(ErpCustomerLoader.changes(erp("  CRA 5  # 10-20 ", "2.9273", "-75.2819"),
				platform("cra 5 # 10-20", "2.92731", "-75.28194")))
			.isEmpty();
	}

	@Test
	void otra_direccion_queda_como_cambio() {
		assertThat(ErpCustomerLoader.changes(erp(null, null, null), platform("Calle 8 # 4-10", null, null)))
			.containsExactly(new Change("address", null, "Calle 8 # 4-10"));
	}

	@Test
	void otra_ubicacion_lleva_latitud_y_longitud() {
		assertThat(ErpCustomerLoader.changes(erp("Calle 8", "2.93", "-75.2819"), platform("Calle 8", "2.9273", "-75.2819")))
			.containsExactly(new Change("latitude", "2.93", "2.9273"), new Change("longitude", "-75.2819", "-75.2819"));
		assertThat(ErpCustomerLoader.changes(erp("Calle 8", "2.9273", null), platform("Calle 8", "2.9273", "-75.2819")))
			.extracting(Change::field)
			.containsExactly("latitude", "longitude");
		assertThat(ErpCustomerLoader.changes(erp("Calle 8", null, null), platform("Calle 8", "2.9273", "-75.2819")))
			.containsExactly(new Change("latitude", null, "2.9273"), new Change("longitude", null, "-75.2819"));
	}

	@Test
	void sin_datos_en_la_plataforma_no_hay_nada_que_comparar() {
		assertThat(ErpCustomerLoader.changes(erp("Calle 8", "2.9273", "-75.2819"), platform(null, null, null))).isEmpty();
	}

	@Test
	void el_codigo_del_canal_sale_del_nombre() {
		assertThat(ErpCustomerLoader.channelCode("Tienda de Barrio")).isEqualTo("tienda_de_barrio");
		assertThat(ErpCustomerLoader.channelCode(" Droguería / Farmacia ")).isEqualTo("drogueria_farmacia");
		assertThat(ErpCustomerLoader.channelCode("Supermercados independientes de cadena regional"))
			.isEqualTo("supermercados_independientes_d")
			.hasSizeLessThanOrEqualTo(30);
		assertThat(ErpCustomerLoader.channelCode("Autoservicios mayoristas grandes"))
			.isEqualTo("autoservicios_mayoristas_grand");
		assertThat(ErpCustomerLoader.channelCode("Autoservicio mayoristas de la Zona"))
			.isEqualTo("autoservicio_mayoristas_de_la");
	}

}
