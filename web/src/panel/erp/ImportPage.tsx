import { Link, useParams, useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { statusBadge } from "./ImportsPage";
import { isRunning, REPORT_LABEL, useImport, useImportIssues } from "./queries";

type Severity = "" | "error" | "warning";

const SEVERITY_LABEL = { error: "Error", warning: "Aviso" } as const;

/** HU-ERP-001 CA1: el resumen de una importación, con lo cargado, los errores y los avisos fila por fila. */
export function ImportPage() {
  const { importId = "" } = useParams();
  const [params, setParams] = useSearchParams();
  const severity = (["error", "warning"].includes(params.get("ver") ?? "") ? params.get("ver") : "") as Severity;
  const page = Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0;
  const result = useImport(importId);
  const running = isRunning(result.data?.status);
  const issues = useImportIssues(importId, severity, page, Boolean(result.data) && !running);

  const show = (value: Severity) => {
    const next = new URLSearchParams();
    if (value) next.set("ver", value);
    setParams(next);
  };

  const goTo = (pageNumber: number) => {
    const next = new URLSearchParams(params);
    next.set("pagina", String(pageNumber));
    setParams(next);
  };

  const data = result.data;
  const info = issues.data?.page;
  return (
    <>
      <p>
        <Link to="/panel/erp/importaciones">← Importaciones</Link>
      </p>
      {result.isError && <ProblemAlert problem={problemOf(result.error)} />}
      {result.isPending && <p>Cargando…</p>}
      {data && (
        <>
          <div className={styles.titleRow}>
            <h1>{data.fileName ?? REPORT_LABEL[data.reportType]}</h1>
            {statusBadge(data.status)}
          </div>
          {running && <Alert tone="info">El reporte se está cargando. Esta página se actualiza sola.</Alert>}
          {(data.status === "rejected" || data.status === "failed") && (
            <Alert tone="error" title={data.status === "rejected" ? "No se cargó: el formato no se reconoce" : "No se cargó"}>
              {data.failureReason} No cambió ningún dato.
            </Alert>
          )}
          <dl className={styles.facts}>
            <dt>Reporte</dt>
            <dd>{REPORT_LABEL[data.reportType]}</dd>
            <dt>Fecha de corte</dt>
            <dd>{data.cutoffDate ?? "—"}</dd>
            <dt>Subida</dt>
            <dd>{formatDate(data.createdAt)}</dd>
            <dt>Filas leídas</dt>
            <dd>{data.rowsRead}</dd>
            <dt>Filas cargadas</dt>
            <dd>{data.rowsLoaded}</dd>
            <dt>Filas con error</dt>
            <dd>{data.rowsWithErrors}</dd>
            <dt>Filas con aviso</dt>
            <dd>{data.rowsWithWarnings}</dd>
          </dl>

          {!running && data.status !== "rejected" && data.status !== "failed" && (
            <>
              <h2>Inconsistencias</h2>
              <p className={styles.muted}>
                Un error deja la fila fuera; un aviso la carga, pero algo no cuadra. Si hay muchas, revisa si el ERP cambió
                el formato del reporte.
              </p>
              <div className={styles.actions}>
                {(["", "error", "warning"] as Severity[]).map((value) => (
                  <Button key={value || "todas"} variant={severity === value ? "secondary" : "ghost"} aria-pressed={severity === value} onClick={() => show(value)}>
                    {value === "" ? "Todas" : value === "error" ? "Errores" : "Avisos"}
                  </Button>
                ))}
              </div>
              {issues.isError && <ProblemAlert problem={problemOf(issues.error)} />}
              {issues.data && issues.data.items.length === 0 && <p className={styles.muted}>Sin inconsistencias.</p>}
              {issues.data && issues.data.items.length > 0 && (
                <div className={styles.tableWrap}>
                  <table className={styles.table}>
                    <thead>
                      <tr>
                        <th scope="col">Fila</th>
                        <th scope="col">Tipo</th>
                        <th scope="col">Columna</th>
                        <th scope="col">Qué pasó</th>
                      </tr>
                    </thead>
                    <tbody>
                      {issues.data.items.map((issue, index) => (
                        <tr key={`${issue.rowNumber ?? "archivo"}-${issue.field ?? ""}-${index}`}>
                          <td className={styles.nowrap}>{issue.rowNumber ?? "Todo el archivo"}</td>
                          <td>{SEVERITY_LABEL[issue.severity]}</td>
                          <td>{issue.field ?? "—"}</td>
                          <td>{issue.detail}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              {info && info.totalPages > 1 && (
                <nav className={styles.pager} aria-label="Páginas">
                  <Button variant="secondary" disabled={info.number === 0} onClick={() => goTo(info.number)}>
                    Anterior
                  </Button>
                  <span>
                    Página {info.number + 1} de {info.totalPages}
                  </span>
                  <Button variant="secondary" disabled={info.number + 1 >= info.totalPages} onClick={() => goTo(info.number + 2)}>
                    Siguiente
                  </Button>
                </nav>
              )}
            </>
          )}
        </>
      )}
    </>
  );
}
