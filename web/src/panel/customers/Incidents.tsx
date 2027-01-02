import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useId, useRef, useState } from "react";
import { Link } from "react-router";

import { formatDate, formatDay } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Dialog, dialogActions } from "../../components/Dialog";
import { Alert, Button, ProblemAlert, TextAreaField } from "../../components/ui";
import { customerKeys, useIncidents, useSuspensions, type ErpCustomer, type Incident, type Suspension } from "../../customers/queries";
import { panelStyles as styles } from "../PanelLayout";

const LABEL: Record<Incident["incidentType"], string> = { false_order: "Posible orden falsa", delivery_rejection: "Pedido que no recibió" };

/**
 * Los casos de todo el negocio y, si tiene las reservas suspendidas, el aviso. Solo el administrador ve las suspensiones
 * anteriores y la levanta (HU-CUS-003, 12-ux-ui/reservation-suspension.md, S3 y S4).
 */
export function IncidentsPanel({ customer, isAdmin }: { customer: ErpCustomer; isAdmin: boolean }) {
  const incidents = useIncidents(customer.customerId);
  const items = incidents.data?.pages.flatMap((page) => page.items) ?? [];
  const title = useRef<HTMLHeadingElement>(null);
  const [notice, setNotice] = useState<{ tone: "success" | "info"; text: string } | null>(null);
  // El botón que abrió el diálogo ya no está: el foco vuelve al título
  useEffect(() => {
    if (notice) title.current?.focus();
  }, [notice]);

  return (
    <section className={styles.panel} aria-labelledby="customer-incidents">
      <h2 id="customer-incidents" ref={title} tabIndex={-1}>
        Incidencias
      </h2>
      {notice && <Alert tone={notice.tone}>{notice.text}</Alert>}
      {isAdmin ? (
        <AdminSuspension customer={customer} onLifted={setNotice} onOpen={() => setNotice(null)} />
      ) : (
        customer.reservationsSuspended && (
          <Alert tone="info" title="Las reservas de este negocio están suspendidas">
            No puede apartar cajas desde ninguna sucursal hasta que un administrador revise el caso.
          </Alert>
        )
      )}
      {incidents.isPending && <p>Cargando…</p>}
      {incidents.isError && <ProblemAlert problem={problemOf(incidents.error)} />}
      {incidents.data && items.length === 0 && <p className={styles.muted}>Sin incidencias.</p>}
      {items.length > 0 && (
        <ul className={styles.cases}>
          {items.map((item) => (
            <IncidentItem key={item.incidentId} incident={item} />
          ))}
        </ul>
      )}
      {incidents.hasNextPage && (
        <Button variant="secondary" onClick={() => void incidents.fetchNextPage()} disabled={incidents.isFetchingNextPage}>
          {incidents.isFetchingNextPage ? "Cargando…" : "Ver más"}
        </Button>
      )}
      {isAdmin && <PastSuspensions customerId={customer.customerId} />}
    </section>
  );
}

function IncidentItem({ incident }: { incident: Incident }) {
  const date = formatDate(incident.createdAt);
  return (
    <li>
      <strong>
        {LABEL[incident.incidentType]} · {date}
      </strong>
      <p>{[incident.address, incident.createdByName && `La marcó ${incident.createdByName}`].filter(Boolean).join(" · ")}</p>
      <p className={incident.reason ? undefined : styles.muted}>{incident.reason ? `“${incident.reason}”` : "Sin nota"}</p>
      {incident.incidentType === "false_order" && (
        <Link to={`/panel/cotizaciones/${incident.sourceId}`} aria-label={`Ver cotización del ${date}`}>
          Ver cotización
        </Link>
      )}
    </li>
  );
}

type Lifted = (notice: { tone: "success" | "info"; text: string }) => void;

/** Desde cuándo y por qué están suspendidas, y el botón para levantarlas. */
function AdminSuspension({ customer, onLifted, onOpen }: { customer: ErpCustomer; onLifted: Lifted; onOpen: () => void }) {
  const suspensions = useSuspensions(customer.customerId);
  const [lifting, setLifting] = useState(false);
  if (!customer.reservationsSuspended) return null;
  const active = suspensions.data?.find((suspension) => !suspension.liftedAt);
  const branches = customer.account?.branchCount ?? 1;

  return (
    <div className={styles.suspension}>
      <p>
        <strong>{active ? `Reservas suspendidas desde el ${formatDate(active.createdAt)}` : "Las reservas de este negocio están suspendidas"}</strong>
      </p>
      {active && <p>{active.reason}.</p>}
      {branches > 1 && <p>Afecta las {branches} sucursales del negocio.</p>}
      <Button
        variant="secondary"
        onClick={() => {
          onOpen();
          setLifting(true);
        }}
      >
        Levantar suspensión
      </Button>
      {lifting && (
        <LiftDialog
          customer={customer}
          branches={branches}
          onClose={() => setLifting(false)}
          onDone={(notice) => {
            setLifting(false);
            onLifted(notice);
          }}
        />
      )}
    </div>
  );
}

function PastSuspensions({ customerId }: { customerId: string }) {
  const suspensions = useSuspensions(customerId);
  const past = suspensions.data?.filter((suspension): suspension is Suspension & { liftedAt: string } => Boolean(suspension.liftedAt)) ?? [];
  if (suspensions.isError) return <ProblemAlert problem={problemOf(suspensions.error)} />;
  if (past.length === 0) return null;
  return (
    <>
      <h3>Suspensiones anteriores</h3>
      <ul className={styles.cases}>
        {past.map((suspension) => (
          <li key={suspension.suspensionId}>
            <p>
              {formatDay(suspension.createdAt)} a {formatDay(suspension.liftedAt)}
              {suspension.liftedByName && ` · La levantó ${suspension.liftedByName}`}
            </p>
            {suspension.liftNote && <p>“{suspension.liftNote}”</p>}
          </li>
        ))}
      </ul>
    </>
  );
}

/** Pide qué revisó, que es obligatorio. Empieza en "Volver". */
function LiftDialog({ customer, branches, onClose, onDone }: { customer: ErpCustomer; branches: number; onClose: () => void; onDone: Lifted }) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState("");
  const [missing, setMissing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState<unknown>(null);
  const field = useRef<HTMLTextAreaElement>(null);
  const backId = useId();
  useEffect(() => document.getElementById(backId)?.focus(), [backId]);

  const lift = async () => {
    if (!note.trim()) {
      setMissing(true);
      field.current?.focus();
      return;
    }
    setSaving(true);
    setFailed(null);
    const { error, response } = await api.customers
      .POST("/customers/{customerId}/reservation-suspensions/lift", { params: { path: { customerId: customer.customerId } }, body: { note: note.trim() } })
      .catch((cause: unknown) => ({ error: cause, response: undefined }));
    setSaving(false);
    const already = !response?.ok && problemOf(error).code === "reservations_not_suspended";
    if (!response?.ok && !already) return setFailed(error);
    // La suspensión es de todo el negocio: también cambian las fichas de sus otras sucursales
    void queryClient.invalidateQueries({ queryKey: customerKeys.anyCustomer });
    void queryClient.invalidateQueries({ queryKey: customerKeys.anySuspensions });
    onDone(already ? { tone: "info", text: "Esa suspensión ya se había levantado." } : { tone: "success", text: "Levantamos la suspensión." });
  };

  return (
    <Dialog title={`¿Levantar la suspensión de ${customer.businessName}?`} onClose={onClose}>
      <p>
        {`Podrá volver a pedir${branches > 1 ? ` desde sus ${branches} sucursales` : ""} y la cuenta de órdenes falsas empieza de cero.`}
        {customer.account && " Le avisamos al cliente."}
      </p>
      {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
      <TextAreaField
        ref={field}
        label="¿Qué revisaste? (obligatorio)"
        hint="El cliente no lo ve."
        error={missing ? "Escribe qué revisaste." : undefined}
        aria-required="true"
        value={note}
        maxLength={250}
        rows={3}
        onChange={(event) => {
          setNote(event.target.value);
          setMissing(false);
        }}
      />
      <div className={dialogActions}>
        <Button id={backId} variant="ghost" onClick={onClose}>
          Volver
        </Button>
        <Button onClick={() => void lift()} disabled={saving}>
          {saving ? "Levantando…" : "Levantar suspensión"}
        </Button>
      </div>
    </Dialog>
  );
}
