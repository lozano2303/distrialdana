package co.distrialdana.security.service;

import java.util.List;

/** Una página de usuarios, con la paginación del contrato (PageInfo). */
public record UserPage(List<UserSummaryView> items, PageInfo page) {

	public UserPage {
		items = List.copyOf(items);
	}

	public record PageInfo(int number, int size, long totalElements, long totalPages) {
	}

}
