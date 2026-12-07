package co.distrialdana.erp.domain;

/** Los reportes del ERP. Los que todavía no tienen tajada responden 422 report_type_not_available. */
public enum ReportType {

	customers_master(true), sales(false), current_routes(false), products_master(false), stock(false);

	private final boolean available;

	ReportType(boolean available) {
		this.available = available;
	}

	public boolean isAvailable() {
		return available;
	}

}
