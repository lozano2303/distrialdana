package co.distrialdana.erp.domain;

import java.math.BigDecimal;

/** Un cliente del maestro ya traducido: lo que se le entrega a customers. */
public record CustomerRecord(int rowNumber, String erpCode, String businessName, String taxId, int agencyId,
		Integer municipalityId, String address, String zone, BigDecimal latitude, BigDecimal longitude, String channel,
		boolean active) {
}
