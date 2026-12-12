import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert } from "../../components/ui";
import { useErpChanges, type ErpChange } from "../../customers/queries";
import { panelStyles as styles } from "../PanelLayout";

const TYPE_LABEL: Record<ErpChange["changeType"], string> = {
  new_customer: "Cliente nuevo",
  data_update: "Datos que cambiaron",
};

/** Los campos como los lee cartera; el archivo los trae con su nombre técnico. */
const FIELD_LABEL: Record<string, string> = {
  erpCode: "Código",
  documentType: "Tipo de documento",
  taxId: "Documento",
  legalName: "Razón social",
  businessName: "Nombre del negocio",
  phone: "Teléfono",
  email: "Correo",
  address: "Dirección",
  neighborhood: "Barrio",
  municipalityId: "Municipio",
  latitude: "Latitud",
  longitude: "Longitud",
  active: "Estado",
};

/** El estado viaja como true o false; lo demás se muestra tal cual. */
function valueOf(field: string, value: string): string {
  return field === "active" ? (value === "true" ? "Activo" : "Inactivo") : value;
}

/** El nombre del archivo que manda la API en Content-Disposition, o uno por defecto. */
function fileName(response: Response): string {
  const match = /filename="?([^";]+)"?/.exec(response.headers.get("Content-Disposition") ?? "");
  return match?.[1] ?? "cambios-erp.csv";
}

/**
 * HU-CUS-002 CA8: cartera descarga los cambios pendientes, los carga en el ERP y marca como cargados los que ve en
 * pantalla. Descargar no marca nada.
 */
export function ErpChangesPage() {
  const queryClient = useQueryClient();
  const [params, setParams] = useSearchParams();
  const exported = params.get("ver") === "cargados";
  const page = Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0;
  const changes = useErpChanges(exported, page);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const show = (value: string) => {
    const next = new URLSearchParams();
    if (value) next.set("ver", value);
    setParams(next);
  };

  const goTo = (pageNumber: number) => {
    const next = new URLSearchParams(params);
    next.set("pagina", String(pageNumber));
    setParams(next);
  };

  const download = async () => {
    setProblem(null);
    setBusy(true);
    const { data, error, response } = await api.customers.GET("/erp-changes/export", { parseAs: "blob" });
    setBusy(false);
    if (!data) {
      setProblem(problemOf(error));
      return;
    }
    const url = URL.createObjectURL(data as Blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = fileName(response);
    link.click();
    URL.revokeObjectURL(url);
  };

  const items = changes.data?.items ?? [];
  const markShown = async () => {
    setProblem(null);
    setNotice(null);
    setBusy(true);
    const { error, response } = await api.customers.POST("/erp-changes/mark-exported", {
      body: { changeIds: items.map((item) => item.changeId) },
    });
    setBusy(false);
    if (!response.ok) {
      setProblem(problemOf(error));
      return;
    }
    setNotice(items.length === 1 ? "Marcamos 1 cambio como cargado." : `Marcamos ${items.length} cambios como cargados.`);
    await queryClient.invalidateQueries({ queryKey: ["customers", "erp-changes"] });
  };

  const info = changes.data?.page;
  return (
    <>
      <h1>Cambios para el ERP</h1>
      <p className={styles.muted}>
        Clientes nuevos y datos que cambiaron al aprobar los registros. Descarga el archivo, cárgalo en el ERP y marca
        como cargado lo que subiste.
      </p>
      <div className={styles.actions}>
        <Button variant={exported ? "ghost" : "secondary"} onClick={() => show("")} aria-pressed={!exported}>
          Pendientes
        </Button>
        <Button variant={exported ? "secondary" : "ghost"} onClick={() => show("cargados")} aria-pressed={exported}>
          Cargados
        </Button>
        {!exported && (
          <Button onClick={download} disabled={busy || items.length === 0}>
            Descargar para Excel
          </Button>
        )}
      </div>

      {notice && <Alert tone="success">{notice}</Alert>}
      <ProblemAlert problem={problem} />
      {changes.isError && <ProblemAlert problem={problemOf(changes.error)} />}
      {changes.isPending && <p>Cargando…</p>}
      {changes.data && (
        <>
          <p className={styles.muted} aria-live="polite">
            {info?.totalElements === 1 ? "1 cambio" : `${info?.totalElements ?? 0} cambios`}
            {!exported && info && info.totalElements > items.length ? ` (se ven ${items.length}; el archivo los trae todos)` : ""}
          </p>
          {items.length > 0 && (
            <div className={styles.tableWrap}>
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th scope="col">Cliente</th>
                    <th scope="col">Tipo</th>
                    <th scope="col">Qué cambia</th>
                    <th scope="col">{exported ? "Cargado" : "Desde"}</th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((item) => (
                    <tr key={item.changeId}>
                      <td className={styles.nowrap}>{item.erpCode ?? "—"}</td>
                      <td>{TYPE_LABEL[item.changeType]}</td>
                      <td>
                        <ul style={{ margin: 0, paddingLeft: "1.25rem" }}>
                          {item.changes.map((change) => (
                            <li key={change.field}>
                              {FIELD_LABEL[change.field] ?? change.field}: {change.erpValue ? `${valueOf(change.field, change.erpValue)} → ` : ""}
                              {change.newValue ? valueOf(change.field, change.newValue) : "—"}
                            </li>
                          ))}
                        </ul>
                      </td>
                      <td className={styles.nowrap}>{formatDate((exported ? item.exportedAt : item.createdAt) ?? item.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {!exported && items.length > 0 && (
            <div className={styles.actions}>
              <Button variant="secondary" onClick={markShown} disabled={busy}>
                {items.length === 1 ? "Marcar este cambio como cargado" : `Marcar estos ${items.length} como cargados`}
              </Button>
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
  );
}
