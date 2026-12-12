import { Link, useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { problemOf } from "../../api/api";
import { Button, ProblemAlert, SelectField } from "../../components/ui";
import { statusBadge } from "../../customers/MyBusinessPage";
import { STATUS_LABEL, useCoverageNames, useRegistrations } from "../../customers/queries";
import { panelStyles as styles } from "../PanelLayout";
import { ReviewTabs } from "./reviewParts";

/**
 * HU-CUS-002 CA5: los registros por revisar. Las verificaciones rápidas salen primero y luego los más viejos. Sin filtro,
 * el asesor ve los pendientes y los de cartera; cartera, solo los clientes nuevos.
 */
export function RegistrationsPage() {
  const [params, setParams] = useSearchParams();
  const status = params.get("estado") ?? "";
  const page = Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0;
  const registrations = useRegistrations(status, page);
  const names = useCoverageNames();

  const update = (changes: Record<string, string>) => {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value);
      else next.delete(key);
    }
    if (!("pagina" in changes)) next.delete("pagina");
    setParams(next);
  };

  const info = registrations.data?.page;
  return (
    <>
      <ReviewTabs />
      <div className={styles.panel}>
        <div className={styles.filters}>
          <SelectField label="Estado" value={status} onChange={(event) => update({ estado: event.target.value })}>
            <option value="">Por revisar</option>
            {Object.entries(STATUS_LABEL).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </SelectField>
        </div>
      </div>

      {registrations.isError && <ProblemAlert problem={problemOf(registrations.error)} />}
      {registrations.isPending && <p>Cargando…</p>}
      {registrations.data && (
        <>
          <p className={styles.muted} aria-live="polite">
            {info?.totalElements === 1 ? "1 registro" : `${info?.totalElements ?? 0} registros`}
          </p>
          {registrations.data.items.length > 0 && (
            <div className={styles.tableWrap}>
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th scope="col">Negocio</th>
                    <th scope="col">Estado</th>
                    <th scope="col">Agencia</th>
                    <th scope="col">En el ERP</th>
                    <th scope="col">Enviado</th>
                  </tr>
                </thead>
                <tbody>
                  {registrations.data.items.map((item) => (
                    <tr key={item.registrationId}>
                      <td>
                        <Link to={`/panel/clientes/registros/${item.registrationId}`}>{item.businessName}</Link>
                        {item.quickReviewRequested && (
                          <>
                            {" "}
                            <span className={`${styles.badge} ${styles.warn}`}>Verificación rápida</span>
                          </>
                        )}
                      </td>
                      <td>{statusBadge(item.status)}</td>
                      <td>
                        {item.agencyIds.length
                          ? item.agencyIds.map((id) => names.data?.agencies.get(id) ?? `Agencia ${id}`).join(", ")
                          : "Sin agencia"}
                      </td>
                      <td>{item.hasErpMatch ? "Hay coincidencias" : "No aparece"}</td>
                      <td className={styles.nowrap}>{formatDate(item.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {info && info.totalPages > 1 && (
            <nav className={styles.pager} aria-label="Páginas">
              <Button variant="secondary" disabled={info.number === 0} onClick={() => update({ pagina: String(info.number) })}>
                Anterior
              </Button>
              <span>
                Página {info.number + 1} de {info.totalPages}
              </span>
              <Button
                variant="secondary"
                disabled={info.number + 1 >= info.totalPages}
                onClick={() => update({ pagina: String(info.number + 2) })}
              >
                Siguiente
              </Button>
            </nav>
          )}
        </>
      )}
    </>
  );
}
