import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Link } from "react-router";

import { api, problemOf } from "../../api/api";
import { Alert, Button, checkClass, ProblemAlert, TextField } from "../../components/ui";
import { customerKeys, type ErpCustomer } from "../../customers/queries";
import { panelStyles as styles } from "../PanelLayout";
import { adminKeys, useUser } from "../users/queries";
import { StatusBadge } from "../users/UsersPage";

type Feedback = { tone: "success" | "info"; text: string } | { problem: Problem } | null;
type Account = NonNullable<ErpCustomer["account"]>;
type Branch = NonNullable<ErpCustomer["branch"]>;

const STALE = "Alguien cambió esta cuenta mientras la veías. Ya la recargué: revisa y vuelve a intentarlo.";

function FeedbackAlert({ feedback }: { feedback: Feedback }) {
  if (!feedback) return null;
  return "problem" in feedback ? <ProblemAlert problem={feedback.problem} /> : <Alert tone={feedback.tone}>{feedback.text}</Alert>;
}

/**
 * Un botón que no actúa de una vez: abre una confirmación con lo que va a pasar y pide el motivo. El foco entra al
 * motivo; Escape o "Cancelar" la cierran y devuelven el foco al botón.
 */
function ConfirmWithReason({
  action,
  children,
  reasonHint,
  reasonLength,
  erpLabel,
  onConfirm,
}: {
  action: string;
  children: ReactNode;
  reasonHint: string;
  reasonLength: number;
  /** Si el cambio puede ir también al ERP, el texto de la casilla. Viene marcada. */
  erpLabel?: string;
  /** Devuelve true si quedó hecho; si no, la confirmación sigue abierta con lo escrito. */
  onConfirm: (reason: string, syncErp: boolean) => Promise<boolean>;
}) {
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [syncErp, setSyncErp] = useState(true);
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const trigger = useRef<HTMLDivElement>(null);
  const form = useRef<HTMLFormElement>(null);
  const wasOpen = useRef(false);

  useEffect(() => {
    if (open) form.current?.querySelector("input")?.focus();
    else if (wasOpen.current) trigger.current?.querySelector("button")?.focus();
    wasOpen.current = open;
  }, [open]);

  const close = () => {
    setOpen(false);
    setReason("");
    setSyncErp(true);
    setError(undefined);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!reason.trim()) {
      setError("Escribe el motivo: queda en el historial.");
      return;
    }
    setError(undefined);
    setBusy(true);
    const done = await onConfirm(reason.trim(), syncErp);
    setBusy(false);
    if (done) close();
  };

  if (!open) {
    return (
      <div ref={trigger} className={styles.actions}>
        <Button variant="secondary" onClick={() => setOpen(true)}>
          {action}
        </Button>
      </div>
    );
  }
  return (
    <form
      ref={form}
      onSubmit={submit}
      onKeyDown={(event) => {
        if (event.key === "Escape" && !busy) close();
      }}
      noValidate
      aria-label={action}
    >
      <Alert tone="info">{children}</Alert>
      <TextField label="Motivo" maxLength={reasonLength} value={reason} onChange={(event) => setReason(event.target.value)} hint={reasonHint} error={error} />
      {erpLabel && (
        <label className={checkClass}>
          <input type="checkbox" checked={syncErp} onChange={(event) => setSyncErp(event.target.checked)} />
          {erpLabel}
        </label>
      )}
      <div className={styles.actions}>
        <Button type="submit" disabled={busy}>
          {busy ? "Guardando…" : action}
        </Button>
        <Button variant="ghost" onClick={close} disabled={busy}>
          Cancelar
        </Button>
      </div>
    </form>
  );
}

/** HU-CUS-006: la cuenta del cliente, solo para el administrador. Suspenderla es lo mismo que hacerlo desde Usuarios. */
export function AccountPanel({ account }: { account?: Account }) {
  return (
    <section className={styles.panel} aria-labelledby="customer-account">
      <h2 id="customer-account">Cuenta en la plataforma</h2>
      {account ? <AccountStatus account={account} /> : <p className={styles.muted}>Este cliente no tiene cuenta en la plataforma.</p>}
    </section>
  );
}

function AccountStatus({ account }: { account: Account }) {
  const queryClient = useQueryClient();
  const user = useUser(account.userId);
  const [feedback, setFeedback] = useState<Feedback>(null);

  if (user.isPending) return <p>Cargando…</p>;
  if (user.isError) return <ProblemAlert problem={problemOf(user.error)} />;
  const { status } = user.data.user;

  const change = (target: "active" | "suspended", success: string) => async (reason: string) => {
    const { error, response } = await api.security.POST("/users/{userId}/status", {
      params: { path: { userId: account.userId }, header: { "If-Match": user.data.etag } },
      body: { status: target, reason },
    });
    if (response.ok) setFeedback({ tone: "success", text: success });
    else setFeedback(response.status === 412 ? { tone: "info", text: STALE } : { problem: problemOf(error) });
    await queryClient.invalidateQueries({ queryKey: adminKeys.user(account.userId) });
    await queryClient.invalidateQueries({ queryKey: ["admin", "users"] });
    return response.ok;
  };

  return (
    <>
      <dl className={styles.facts}>
        <dt>Estado</dt>
        <dd>
          <StatusBadge status={status} />
        </dd>
      </dl>
      <p>
        <Link to={`/panel/usuarios/${account.userId}`}>Ver en Usuarios</Link>
      </p>
      <FeedbackAlert feedback={feedback} />
      {(status === "active" || status === "locked") && (
        <ConfirmWithReason
          key="suspend"
          action="Suspender cuenta"
          reasonLength={150}
          reasonHint="Hasta 150 caracteres. Queda en el historial y en la auditoría."
          onConfirm={change("suspended", "Suspendimos la cuenta.")}
        >
          No podrá ingresar y se cierran sus sesiones.
          {account.branchCount > 1 && ` La cuenta es una sola: afecta sus ${account.branchCount} sucursales.`}
        </ConfirmWithReason>
      )}
      {status === "suspended" && (
        <ConfirmWithReason
          key="activate"
          action="Reactivar cuenta"
          reasonLength={150}
          reasonHint="Hasta 150 caracteres. Queda en el historial y en la auditoría."
          onConfirm={change("active", "Reactivamos la cuenta.")}
        >
          El cliente podrá ingresar otra vez.
        </ConfirmWithReason>
      )}
    </>
  );
}

/** HU-CUS-007: la sucursal de este cliente. El estado lo ve el personal; solo el administrador la cambia. */
export function BranchPanel({ customer, branch }: { customer: ErpCustomer; branch: Branch }) {
  const queryClient = useQueryClient();
  const [feedback, setFeedback] = useState<Feedback>(null);
  const { account } = customer;
  const address = customer.address ?? customer.businessName;

  const change = (action: "disable" | "enable", success: string) => async (reason: string, syncErp: boolean) => {
    const { error, response } = await api.customers.POST(`/customers/{customerId}/branch/${action}`, {
      params: { path: { customerId: customer.customerId } },
      body: { reason, syncErp },
    });
    setFeedback(response.ok ? { tone: "success", text: success } : { problem: problemOf(error) });
    await queryClient.invalidateQueries({ queryKey: customerKeys.customer(customer.customerId) });
    await queryClient.invalidateQueries({ queryKey: ["customers", "erp-changes"] });
    return response.ok;
  };

  return (
    <section className={styles.panel} aria-labelledby="customer-branch">
      <h2 id="customer-branch">Sucursal</h2>
      <dl className={styles.facts}>
        <dt>Estado</dt>
        <dd>
          <span className={`${styles.badge} ${branch.disabled ? styles.warn : styles.active}`}>{branch.disabled ? "Deshabilitada" : "Habilitada"}</span>
        </dd>
        {branch.disabled && (
          <>
            <dt>Motivo</dt>
            <dd>{branch.disabledReason}</dd>
          </>
        )}
      </dl>
      <FeedbackAlert feedback={feedback} />
      {account && !branch.disabled && (
        <ConfirmWithReason
          key="disable"
          action="Deshabilitar sucursal"
          reasonLength={250}
          reasonHint="El cliente lo va a leer. Por ejemplo: la tienda cerró."
          erpLabel="Inactivar también en el ERP: pasa a la lista de cambios que carga cartera."
          onConfirm={change("disable", "Deshabilitamos la sucursal. Al cliente le llega el aviso.")}
        >
          El cliente no podrá pedir desde {address}. {remaining(account)}
        </ConfirmWithReason>
      )}
      {account && branch.disabled && (
        <ConfirmWithReason
          key="enable"
          action="Habilitar sucursal"
          reasonLength={250}
          reasonHint="Queda en la auditoría."
          erpLabel="Activar también en el ERP: pasa a la lista de cambios que carga cartera."
          onConfirm={change("enable", "Habilitamos la sucursal. Al cliente le llega el aviso.")}
        >
          El cliente podrá pedir otra vez desde {address}.
        </ConfirmWithReason>
      )}
    </section>
  );
}

/** Con qué queda el cliente si se deshabilita esta sucursal, que sigue habilitada. */
function remaining(account: Account): string {
  const others = account.enabledBranchCount - 1;
  if (others <= 0) return "Es su única sucursal habilitada: el cliente no tendrá desde dónde pedir.";
  return others === 1 ? "Su otra sucursal y su cuenta siguen igual." : `Sus otras ${others} sucursales y su cuenta siguen igual.`;
}
