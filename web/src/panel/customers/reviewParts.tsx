import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { NavLink } from "react-router";

import { problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert, TextAreaField } from "../../components/ui";
import styles from "../../customers/Business.module.css";
import type { ErpCustomer } from "../../customers/queries";
import { panelStyles } from "../PanelLayout";

// Lo que comparten la revisión de un registro y la de un cambio del negocio (HU-CUS-002 y HU-CUS-005)

/** El título de la sección y sus dos pestañas. */
export function ReviewTabs() {
  return (
    <>
      <h1>Registros de clientes</h1>
      <nav aria-label="Registros y cambios" className={panelStyles.tabs}>
        <NavLink to="/panel/clientes/registros" end className={panelStyles.tab}>
          Registros
        </NavLink>
        <NavLink to="/panel/clientes/registros/cambios" className={panelStyles.tab}>
          Cambios
        </NavLink>
      </nav>
    </>
  );
}

/**
 * Corre una acción de la revisión, que va con If-Match. Si alguien más lo movió mientras tanto (412), vuelve a cargar y
 * lo explica con {@code movedText}.
 */
export function useReviewAction(movedText: string) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [notice, setNotice] = useState<{ tone: "success" | "info"; text: string } | null>(null);
  const reload = () => queryClient.invalidateQueries({ queryKey: ["customers"] });

  /** Devuelve true si quedó hecha. */
  const act = async (run: () => Promise<{ response: Response; error?: unknown }>, done: string): Promise<boolean> => {
    setProblem(null);
    setNotice(null);
    setBusy(true);
    const { response, error } = await run();
    setBusy(false);
    if (!response.ok) {
      const failure = problemOf(error);
      if (failure.status === 412) {
        await reload();
        setNotice({ tone: "info", text: movedText });
      } else {
        setProblem(failure);
      }
      return false;
    }
    setNotice({ tone: "success", text: done });
    await reload();
    return true;
  };

  const feedback: ReactNode = (
    <>
      {notice && <Alert tone={notice.tone}>{notice.text}</Alert>}
      <ProblemAlert problem={problem} />
    </>
  );
  return { act, busy, feedback };
}

/** Pide el motivo, que le llega al cliente. */
export function RejectPanel({
  title,
  action,
  busy,
  onReject,
  onClose,
}: {
  title: string;
  action: string;
  busy: boolean;
  onReject: (note: string) => void;
  onClose: () => void;
}) {
  const [note, setNote] = useState("");
  return (
    <section className={styles.panel} aria-labelledby="reject-title">
      <h2 id="reject-title">{title}</h2>
      <TextAreaField
        label="Motivo"
        hint="Le llega al cliente tal cual. Máximo 250 caracteres."
        maxLength={250}
        value={note}
        onChange={(event) => setNote(event.target.value)}
      />
      <div className={styles.actions}>
        <Button onClick={() => onReject(note.trim())} disabled={busy || !note.trim()}>
          {action} con este motivo
        </Button>
        <Button variant="ghost" onClick={onClose}>
          Cancelar
        </Button>
      </div>
    </section>
  );
}

/** Los clientes del ERP en una lista desplegable. */
export function ErpCustomerOptions({ customers }: { customers: ErpCustomer[] }) {
  return customers.map((customer) => (
    <option key={customer.customerId} value={customer.customerId}>
      {customer.erpCode} · {customer.businessName}
      {customer.address ? ` · ${customer.address}` : ""}
      {customer.active ? "" : " (inactivo)"}
    </option>
  ));
}

export function ErpFacts({ customer, municipality }: { customer: ErpCustomer; municipality: (id: number) => string }) {
  return (
    <dl className={styles.facts}>
      <dt>Código</dt>
      <dd>
        {customer.erpCode}
        {customer.active ? "" : " (inactivo)"}
      </dd>
      <dt>Dirección</dt>
      <dd>{customer.address ?? "—"}</dd>
      <dt>Municipio</dt>
      <dd>{customer.municipalityId != null ? municipality(customer.municipalityId) : "—"}</dd>
      <dt>Ubicación</dt>
      <dd>{customer.latitude != null ? `${customer.latitude}, ${customer.longitude}` : "Sin GPS"}</dd>
    </dl>
  );
}
