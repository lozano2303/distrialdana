import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useRef, useState, type FormEvent } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { IMPORT_STATUS_LABEL, REPORT_LABEL, todayInColombia, uploadErpReport, useImports, type ErpImport } from "./queries";

/** El estado con su color: verde si cargó limpio, amarillo si hay que revisar algo. */
export function statusBadge(status: ErpImport["status"]) {
  const tone = status === "completed" ? styles.active : status === "received" || status === "processing" ? styles.neutral : styles.warn;
  return <span className={`${styles.badge} ${tone}`}>{IMPORT_STATUS_LABEL[status]}</span>;
}

/**
 * HU-ERP-001: el administrador sube el reporte del ERP en Excel y ve cómo quedó cada importación. Por ahora solo el
 * maestro de clientes (06-data/erp-reports.md).
 */
export function ImportsPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const page = Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0;
  const imports = useImports(page);
  const fileInput = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [cutoffDate, setCutoffDate] = useState(todayInColombia());
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!file) return;
    setProblem(null);
    setBusy(true);
    try {
      const stored = await uploadErpReport(file);
      const { data, error } = await api.erp.POST("/imports", {
        body: { reportType: "customers_master", fileId: stored.fileId, cutoffDate },
      });
      if (!data) throw problemOf(error);
      await queryClient.invalidateQueries({ queryKey: ["erp", "imports"] });
      navigate(`/panel/erp/importaciones/${data.importId}`);
    } catch (error) {
      setProblem(problemOf(error));
    } finally {
      setBusy(false);
    }
  };

  const goTo = (pageNumber: number) => {
    const next = new URLSearchParams(params);
    next.set("pagina", String(pageNumber));
    setParams(next);
  };

  const items = imports.data?.items ?? [];
  const info = imports.data?.page;
  return (
    <>
      <h1>Importaciones del ERP</h1>
      <p className={styles.muted}>
        Sube el reporte en Excel tal como lo exporta el ERP. Se carga en segundo plano: si algo no cuadra, lo ves fila por
        fila. Lo que el cliente dio en su registro no se pisa.
      </p>

      <form className={styles.panel} onSubmit={submit} aria-label="Subir un reporte">
        <div className={styles.filters}>
          <SelectField label="Reporte" value="customers_master" disabled>
            <option value="customers_master">{REPORT_LABEL.customers_master}</option>
          </SelectField>
          <TextField
            label="Fecha de corte"
            type="date"
            value={cutoffDate}
            max={todayInColombia()}
            onChange={(event) => setCutoffDate(event.target.value)}
            required
          />
          <TextField
            ref={fileInput}
            label="Archivo (.xlsx)"
            type="file"
            accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
          />
        </div>
        <div className={styles.actions}>
          <Button type="submit" disabled={busy || !file}>
            {busy ? "Subiendo…" : "Subir e importar"}
          </Button>
        </div>
        <ProblemAlert problem={problem} />
      </form>

      {imports.isError && <ProblemAlert problem={problemOf(imports.error)} />}
      {imports.isPending && <p>Cargando…</p>}
      {imports.data && items.length === 0 && <p className={styles.muted}>Todavía no hay importaciones.</p>}
      {items.length > 0 && (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Subida</th>
                <th scope="col">Archivo</th>
                <th scope="col">Reporte</th>
                <th scope="col">Corte</th>
                <th scope="col">Estado</th>
                <th scope="col">Filas cargadas</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.importId}>
                  <td className={styles.nowrap}>{formatDate(item.createdAt)}</td>
                  <td>
                    <Link to={item.importId}>{item.fileName ?? "Sin nombre"}</Link>
                  </td>
                  <td>{REPORT_LABEL[item.reportType]}</td>
                  <td className={styles.nowrap}>{item.cutoffDate ?? "—"}</td>
                  <td>{statusBadge(item.status)}</td>
                  <td className={styles.nowrap}>
                    {item.rowsLoaded} de {item.rowsRead}
                  </td>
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
  );
}
