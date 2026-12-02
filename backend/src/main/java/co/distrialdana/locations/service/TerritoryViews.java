package co.distrialdana.locations.service;

import java.util.List;

/** Lo que devuelven las rutas de ubicaciones (contracts/04-locations.yaml). */
public final class TerritoryViews {

	private TerritoryViews() {
	}

	public record DepartmentView(int departmentId, String daneCode, String name) {
	}

	/** {@code agencyId} y {@code agencyName} son null si ninguna agencia lo atiende: fuera de cobertura. */
	public record MunicipalityView(int municipalityId, String daneCode, String name, String departmentName,
			Integer agencyId, String agencyName) {
	}

	public record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

	public record MunicipalityPage(List<MunicipalityView> items, PageInfo page) {

		public MunicipalityPage {
			items = List.copyOf(items);
		}

	}

	public record AgencyView(int agencyId, String name, int municipalityId, String municipalityName,
			boolean isHeadquarters, boolean isActive, List<MunicipalityView> coverage) {

		public AgencyView {
			coverage = List.copyOf(coverage);
		}

	}

	/** Una agencia activa tal como se ve sin sesión, en Contacto (CA5). */
	public record PublicAgencyView(int agencyId, String name, String municipalityName, String departmentName,
			boolean isHeadquarters, List<CoveredMunicipalityView> municipalities) {

		public PublicAgencyView {
			municipalities = List.copyOf(municipalities);
		}

	}

	public record CoveredMunicipalityView(int municipalityId, String name, String departmentName) {
	}

}
