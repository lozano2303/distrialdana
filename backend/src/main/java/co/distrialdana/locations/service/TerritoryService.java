package co.distrialdana.locations.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.locations.service.TerritoryViews.AgencyView;
import co.distrialdana.locations.service.TerritoryViews.CoveredMunicipalityView;
import co.distrialdana.locations.service.TerritoryViews.DepartmentView;
import co.distrialdana.locations.service.TerritoryViews.MunicipalityPage;
import co.distrialdana.locations.service.TerritoryViews.MunicipalityView;
import co.distrialdana.locations.service.TerritoryViews.PageInfo;
import co.distrialdana.locations.service.TerritoryViews.PublicAgencyView;

/**
 * Consultas del territorio (HU-LOC-001): departamentos, municipios con la agencia que los atiende y las agencias con su
 * cobertura. El SQL es fijo; los filtros opcionales van como parámetros.
 */
@Service
public class TerritoryService {

	static final int MAX_QUERY_LENGTH = 80;

	private static final String MUNICIPALITY_COLUMNS = """
			select m.municipality_id, m.dane_code, m.name, d.name as department_name,
			       a.agency_id, a.name as agency_name
			from locations.municipality m
			join locations.department d on d.department_id = m.department_id
			left join locations.agency_coverage c on c.municipality_id = m.municipality_id
			left join locations.agency a on a.agency_id = c.agency_id
			""";

	private static final String MUNICIPALITY_FILTER = """
			where (cast(:departmentId as integer) is null or m.department_id = :departmentId)
			  and (cast(:q as text) is null or locations.search_key(m.name) like '%' || locations.search_key(:q) || '%')
			""";

	private final NamedParameterJdbcTemplate jdbc;

	TerritoryService(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public List<DepartmentView> departments() {
		return jdbc.query("select department_id, dane_code, name from locations.department order by name",
				(rs, row) -> new DepartmentView(rs.getInt("department_id"), rs.getString("dane_code"),
						rs.getString("name")));
	}

	/**
	 * Busca por nombre con o sin tildes y sin importar mayúsculas (CA2). Primero los que empiezan por lo que se buscó.
	 */
	@Transactional(readOnly = true)
	public MunicipalityPage searchMunicipalities(String q, Integer departmentId, int page, int size) {
		String query = q == null || q.isBlank() ? null : q.strip();
		if (query != null && query.length() > MAX_QUERY_LENGTH) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "La búsqueda es muy larga",
					"Escribe máximo " + MAX_QUERY_LENGTH + " caracteres.");
		}
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("departmentId", departmentId)
			.addValue("q", query == null ? null : escapeLike(query))
			.addValue("limit", size)
			.addValue("offset", (long) page * size);
		Long total = jdbc.queryForObject(
				"select count(*) from locations.municipality m " + MUNICIPALITY_FILTER, params, Long.class);
		List<MunicipalityView> items = jdbc.query(MUNICIPALITY_COLUMNS + MUNICIPALITY_FILTER + """
				order by (cast(:q as text) is not null
				          and locations.search_key(m.name) like locations.search_key(:q) || '%') desc,
				         m.name, d.name
				limit :limit offset :offset
				""", params, TerritoryService::municipality);
		long count = total == null ? 0 : total;
		return new MunicipalityPage(items, new PageInfo(page, size, count, (count + size - 1) / size));
	}

	/** Las agencias, la sede principal primero, cada una con su municipio y los que atiende (CA1). */
	@Transactional(readOnly = true)
	public List<AgencyView> agencies() {
		return agencies(null);
	}

	@Transactional(readOnly = true)
	public Optional<AgencyView> agency(int agencyId) {
		return agencies(agencyId).stream().findFirst();
	}

	/**
	 * La cobertura que ve cualquiera, sin sesión (CA5): solo las agencias activas, la sede principal primero, con su
	 * municipio y los que atienden. Nada interno, como si está activa o su versión.
	 */
	@Transactional(readOnly = true)
	public List<PublicAgencyView> publicCoverage() {
		Map<Integer, List<CoveredMunicipalityView>> coverage = new LinkedHashMap<>();
		jdbc.query("""
				select c.agency_id, m.municipality_id, m.name, d.name as department_name
				from locations.agency_coverage c
				join locations.agency a on a.agency_id = c.agency_id
				join locations.municipality m on m.municipality_id = c.municipality_id
				join locations.department d on d.department_id = m.department_id
				where a.is_active
				order by m.name, d.name
				""", (ResultSet rs) -> {
			coverage.computeIfAbsent(rs.getInt("agency_id"), id -> new ArrayList<>())
				.add(new CoveredMunicipalityView(rs.getInt("municipality_id"), rs.getString("name"),
						rs.getString("department_name")));
		});
		return jdbc.query("""
				select a.agency_id, a.name, m.name as municipality_name, d.name as department_name, a.is_headquarters
				from locations.agency a
				join locations.municipality m on m.municipality_id = a.municipality_id
				join locations.department d on d.department_id = m.department_id
				where a.is_active
				order by a.is_headquarters desc, a.name
				""", (rs, row) -> {
			int id = rs.getInt("agency_id");
			return new PublicAgencyView(id, rs.getString("name"), rs.getString("municipality_name"),
					rs.getString("department_name"), rs.getBoolean("is_headquarters"), coverage.getOrDefault(id, List.of()));
		});
	}

	private List<AgencyView> agencies(Integer agencyId) {
		MapSqlParameterSource params = new MapSqlParameterSource("agencyId", agencyId);
		Map<Integer, List<MunicipalityView>> coverage = new LinkedHashMap<>();
		jdbc.query(MUNICIPALITY_COLUMNS + """
				where c.agency_id is not null and (cast(:agencyId as integer) is null or c.agency_id = :agencyId)
				order by m.name, d.name
				""", params, (ResultSet rs) -> {
			MunicipalityView municipality = municipality(rs, 0);
			coverage.computeIfAbsent(municipality.agencyId(), id -> new ArrayList<>()).add(municipality);
		});
		return jdbc.query("""
				select a.agency_id, a.name, a.municipality_id, m.name as municipality_name, a.is_headquarters, a.is_active
				from locations.agency a
				join locations.municipality m on m.municipality_id = a.municipality_id
				where cast(:agencyId as integer) is null or a.agency_id = :agencyId
				order by a.is_headquarters desc, a.is_active desc, a.name
				""", params, (rs, row) -> {
			int id = rs.getInt("agency_id");
			return new AgencyView(id, rs.getString("name"), rs.getInt("municipality_id"),
					rs.getString("municipality_name"), rs.getBoolean("is_headquarters"), rs.getBoolean("is_active"),
					coverage.getOrDefault(id, List.of()));
		});
	}

	private static MunicipalityView municipality(ResultSet rs, int row) throws SQLException {
		int agencyId = rs.getInt("agency_id");
		Integer agency = rs.wasNull() ? null : agencyId;
		return new MunicipalityView(rs.getInt("municipality_id"), rs.getString("dane_code"), rs.getString("name"),
				rs.getString("department_name"), agency, rs.getString("agency_name"));
	}

	/** Lo que escribe la persona se busca tal cual: % y _ no son comodines. */
	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
