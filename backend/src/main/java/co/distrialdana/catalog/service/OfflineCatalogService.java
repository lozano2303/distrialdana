package co.distrialdana.catalog.service;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.catalog.service.CatalogViews.CatalogChange;
import co.distrialdana.catalog.service.CatalogViews.CatalogChangesPage;
import co.distrialdana.platform.ApiException;

/**
 * El catálogo para la app de campo sin internet (HU-CAT-005, ADR-009). Cada tabla del catálogo se lee por su
 * {@code updated_at}: lo activo sale como {@code upsert} con sus datos y lo desactivado o retirado, como {@code remove}.
 * Sin {@code since} es la primera descarga y solo sale lo activo. Nunca lleva precios ni stock.
 * <p>
 * El orden es por hora del cambio, entidad e id, y el cursor guarda esos tres: una fila que cambia mientras la app baja
 * las páginas se corre al final y llega otra vez, nunca se pierde.
 */
@Service
public class OfflineCatalogService {

	/** La app guarda esta hora como su próximo {@code since}: el margen cubre lo que se estaba guardando justo ahora. */
	static final Duration SERVER_TIME_MARGIN = Duration.ofMinutes(2);

	private static final Pattern CURSOR = Pattern.compile("(-?\\d{1,20}):([1-8]):([0-9a-f-]{1,36})");

	/**
	 * Una fila por cambio. {@code sort_key} ordena los ids: los números con ceros a la izquierda, para que 10 vaya
	 * después de 9, y los UUID tal cual.
	 */
	private static final String CHANGES = """
			with changes as (
			  select l.updated_at as changed_at, 1 as rank, lpad(l.product_line_id::text, 20, '0') as sort_key,
			         'line' as entity, l.product_line_id::text as id, l.is_active as alive,
			         jsonb_build_object('lineId', l.product_line_id, 'code', l.code, 'name', l.name,
			                            'sortOrder', l.sort_order) as data
			  from catalog.product_line l
			  union all
			  select c.updated_at, 2, lpad(c.category_id::text, 20, '0'), 'category', c.category_id::text, c.is_active,
			         jsonb_build_object('categoryId', c.category_id, 'lineId', c.product_line_id, 'name', c.name,
			                            'sortOrder', c.sort_order)
			  from catalog.category c
			  union all
			  select s.updated_at, 3, lpad(s.segment_id::text, 20, '0'), 'segment', s.segment_id::text, s.is_active,
			         jsonb_build_object('segmentId', s.segment_id, 'categoryId', s.category_id, 'name', s.name,
			                            'sortOrder', s.sort_order)
			  from catalog.segment s
			  union all
			  select pa.updated_at, 4, lpad(pa.partner_id::text, 20, '0'), 'partner', pa.partner_id::text, pa.is_active,
			         jsonb_build_object('partnerId', pa.partner_id, 'lineId', pa.product_line_id, 'code', pa.code,
			                            'name', pa.name, 'logoFileId', pa.logo_file_id, 'sortOrder', pa.sort_order)
			  from catalog.partner pa
			  union all
			  select b.updated_at, 5, lpad(b.brand_id::text, 20, '0'), 'brand', b.brand_id::text, b.is_active,
			         jsonb_build_object('brandId', b.brand_id, 'partnerId', b.partner_id, 'name', b.name)
			  from catalog.brand b
			  union all
			  select p.updated_at, 6, p.product_id::text, 'product', p.product_id::text, p.is_active,
			         jsonb_build_object('productId', p.product_id, 'brandId', p.brand_id, 'segmentId', p.segment_id,
			                            'slug', p.slug, 'description', p.description,
			                            'name', coalesce(p.commercial_name,
			                                             (select pr.short_name from catalog.presentation pr
			                                              where pr.product_id = p.product_id
			                                              order by pr.is_active desc, pr.sort_order, pr.reference
			                                              limit 1),
			                                             p.slug))
			  from catalog.product p
			  union all
			  select pr.updated_at, 7, pr.presentation_id::text, 'presentation', pr.presentation_id::text, pr.is_active,
			         jsonb_build_object('presentationId', pr.presentation_id, 'productId', pr.product_id,
			                            'reference', pr.reference, 'shortName', pr.short_name,
			                            'packaging', pr.packaging, 'unitsPerBox', pr.units_per_box,
			                            'sortOrder', pr.sort_order)
			  from catalog.presentation pr
			  union all
			  select i.updated_at, 8, lpad(i.product_image_id::text, 20, '0'), 'product_image', i.product_image_id::text,
			         i.removed_at is null,
			         jsonb_build_object('imageId', i.product_image_id, 'productId', i.product_id,
			                            'presentationId', i.presentation_id, 'fileId', i.stored_file_id,
			                            'sortOrder', i.sort_order)
			  from catalog.product_image i
			)
			select changed_at, rank, sort_key, entity, id, alive, data::text as data
			from changes
			where (cast(:since as timestamptz) is null and alive or changed_at >= cast(:since as timestamptz))
			  and (cast(:afterAt as timestamptz) is null
			       or (changed_at, rank, sort_key collate "C") > (cast(:afterAt as timestamptz), :afterRank, :afterKey))
			order by changed_at, rank, sort_key collate "C"
			limit :limit
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final Clock clock;

	OfflineCatalogService(NamedParameterJdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Una página de cambios desde {@code since} (null: la primera descarga), siguiendo el cursor {@code after}. */
	@Transactional(readOnly = true)
	public CatalogChangesPage changes(Instant since, int limit, String after) {
		Instant serverTime = clock.instant().minus(SERVER_TIME_MARGIN);
		Position position = after == null ? null : decode(after);
		List<Row> rows = jdbc.query(CHANGES, new MapSqlParameterSource()
			.addValue("since", since == null ? null : Timestamp.from(since))
			.addValue("afterAt", position == null ? null : Timestamp.from(position.changedAt()))
			.addValue("afterRank", position == null ? 0 : position.rank())
			.addValue("afterKey", position == null ? "" : position.sortKey())
			.addValue("limit", limit + 1), OfflineCatalogService::row);
		String next = null;
		if (rows.size() > limit) {
			rows = rows.subList(0, limit);
			next = encode(rows.getLast().position());
		}
		return new CatalogChangesPage(rows.stream().map(Row::change).toList(), serverTime, next);
	}

	private record Position(Instant changedAt, int rank, String sortKey) {
	}

	private record Row(Position position, CatalogChange change) {
	}

	private static Row row(ResultSet rs, int rowNum) throws SQLException {
		Instant changedAt = rs.getTimestamp("changed_at").toInstant();
		boolean alive = rs.getBoolean("alive");
		CatalogChange change = new CatalogChange(rs.getString("entity"), rs.getString("id"),
				alive ? "upsert" : "remove", alive ? rs.getString("data") : null, changedAt);
		return new Row(new Position(changedAt, rs.getInt("rank"), rs.getString("sort_key")), change);
	}

	/** La hora va en microsegundos, que es lo que guarda PostgreSQL. */
	private static String encode(Position position) {
		long micros = ChronoUnit.MICROS.between(Instant.EPOCH, position.changedAt());
		String raw = micros + ":" + position.rank() + ":" + position.sortKey();
		return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
	}

	private static Position decode(String cursor) {
		try {
			Matcher matcher = CURSOR
				.matcher(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
			if (matcher.matches()) {
				Instant changedAt = Instant.EPOCH.plus(Long.parseLong(matcher.group(1)), ChronoUnit.MICROS);
				return new Position(changedAt, Integer.parseInt(matcher.group(2)), matcher.group(3));
			}
		}
		catch (IllegalArgumentException | ArithmeticException ex) {
			// cae al 400 de abajo
		}
		throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_cursor", "El cursor no es válido",
				"Usa el nextCursor que devolvió la página anterior.");
	}

}
