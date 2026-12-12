import { Link, useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { problemOf } from "../../api/api";
import { Button, ProblemAlert, SelectField } from "../../components/ui";
import { useCoverageNames } from "../../customers/queries";
import { panelStyles as styles } from "../PanelLayout";
import { changeBadge } from "./changeBadge";
import { CHANGE_STATUS_LABEL, CHANGE_TYPE_LABEL, useBusinessChangeList } from "./changeQueries";
import { ReviewTabs } from "./reviewParts";

/**
 * HU-CUS-005 CA4: los cambios que piden los clientes de su negocio aprobado. Sin filtro, el asesor ve los abiertos;
 * cartera, solo las sucursales nuevas que esperan su código.
 */
export function BusinessChangesPage() {
  const [params, setParams] = useSearchParams();
  const status = params.get("estado") ?? "";
  const page = Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0;
  const changes = useBusinessChangeList(status, page);
  const names = useCoverageNames();
  const info = changes.data?.page;
  const total = info?.totalElements ?? 0;

  const goTo = (next: number) => setParams({ ...(status && { estado: status }), ...(next > 0 && { pagina: String(next + 1) }) });

  return (
    <>
      <ReviewTabs />
      <div className={styles.panel}>
        <div className={styles.filters}>
          <SelectField label="Estado" value={status} onChange={(event) => setParams(event.target.value ? { estado: event.target.value } : {})}>
            <option value="">Por revisar</option>
            {Object.entries(CHANGE_STATUS_LABEL).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </SelectField>
        </div>
      </div>

      {changes.isError && <ProblemAlert problem={problemOf(changes.error)} />}
      {changes.isPending && <p>Cargando…</p>}
      {changes.data && (
        <>
          <p className={styles.muted} aria-live="polite">
            {total === 1 ? "1 cambio" : `${total} cambios`}
          </p>
          {changes.data.items.length > 0 && (
            <div className={styles.tableWrap}>
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th scope="col">Negocio</th>
                    <th scope="col">Qué cambia</th>
                    <th scope="col">Estado</th>
                    <th scope="col">Agencia</th>
                    <th scope="col">Enviado</th>
                  </tr>
                </thead>
                <tbody>
                  {changes.data.items.map((item) => (
                    <tr key={item.changeId}>
                      <td>
                        <Link to={`/panel/clientes/registros/cambios/${item.changeId}`}>{item.businessName}</Link>
                      </td>
                      <td>{CHANGE_TYPE_LABEL[item.changeType]}</td>
                      <td>{changeBadge(item.status)}</td>
                      <td>
                        {item.agencyIds.length
                          ? item.agencyIds.map((id) => names.data?.agencies.get(id) ?? `Agencia ${id}`).join(", ")
                          : "Sin agencia"}
                      </td>
                      <td className={styles.nowrap}>{formatDate(item.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {info && info.totalPages > 1 && (
            <nav className={styles.pager} aria-label="Páginas">
              <Button variant="secondary" disabled={info.number === 0} onClick={() => goTo(info.number - 1)}>
                Anterior
              </Button>
              <span>
                Página {info.number + 1} de {info.totalPages}
              </span>
              <Button variant="secondary" disabled={info.number + 1 >= info.totalPages} onClick={() => goTo(info.number + 1)}>
                Siguiente
              </Button>
            </nav>
          )}
        </>
      )}
    </>
  );
}
