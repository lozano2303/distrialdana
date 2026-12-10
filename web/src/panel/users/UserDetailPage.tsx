import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent, type ReactNode } from "react";
import { Link, useParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import { useSession } from "../../session/SessionProvider";
import { STATUS_LABEL } from "../access";
import { panelStyles as styles } from "../PanelLayout";
import { adminKeys, displayName, useRoles, useUser, type UserSummary } from "./queries";
import { LockBadge, StatusBadge, useLockedUntil } from "./UsersPage";

type Where = "account" | "roles" | "status";
type Feedback = { where: Where; tone: "success" | "info"; text: string } | { where: Where; problem: Problem } | null;

const STALE = "Alguien cambió este usuario mientras lo veías. Ya lo recargué: revisa y vuelve a intentarlo.";

/** HU-SEC-005: el detalle de un usuario, con sus roles, su estado y el desbloqueo. */
export function UserDetailPage() {
  const { userId = "" } = useParams();
  const user = useUser(userId);
  return (
    <>
      <p>
        <Link to="/panel/usuarios">← Volver a usuarios</Link>
      </p>
      {user.isPending && <p>Cargando…</p>}
      {user.isError && <ProblemAlert problem={problemOf(user.error)} />}
      {user.data && <UserDetail user={user.data.user} etag={user.data.etag} />}
    </>
  );
}

function UserDetail({ user, etag }: { user: UserSummary; etag: string }) {
  const queryClient = useQueryClient();
  const [feedback, setFeedback] = useState<Feedback>(null);

  /**
   * Lo que tienen en común los tres cambios: mostrar el resultado en la sección donde se hizo (no arriba de la
   * página, donde no se ve) y volver a leer el usuario.
   */
  const after = (where: Where) => async (error: unknown, success: string) => {
    if (error) {
      const failure = problemOf(error);
      setFeedback(failure.status === 412 ? { where, tone: "info", text: STALE } : { where, problem: failure });
    } else {
      setFeedback({ where, tone: "success", text: success });
    }
    await queryClient.invalidateQueries({ queryKey: adminKeys.user(user.userId) });
    await queryClient.invalidateQueries({ queryKey: ["admin", "users"] });
    return !error;
  };

  const { session } = useSession();
  const [changingStatus, setChangingStatus] = useState(false);
  const lockedUntil = useLockedUntil(user.lockedUntil);
  const locked = user.status === "locked" || lockedUntil !== null;
  const isMe = session.status === "authenticated" && session.me.userId === user.userId;

  return (
    <>
      <h1>{displayName(user)}</h1>

      <section className={styles.panel} aria-labelledby="user-facts">
        <h2 id="user-facts">Cuenta</h2>
        <dl className={styles.facts}>
          <dt>Correo</dt>
          <dd>{user.email}</dd>
          <dt>Tipo</dt>
          <dd>{user.userType === "internal" ? "Interna" : "Cliente"}</dd>
          <dt>Estado</dt>
          <dd>
            <StatusBadge status={user.status} /> <LockBadge lockedUntil={user.lockedUntil} />
            {!isMe && !changingStatus && (
              <>
                {" "}
                <Button variant="secondary" onClick={() => setChangingStatus(true)}>
                  Cambiar estado
                </Button>
              </>
            )}
          </dd>
          <dt>Último ingreso</dt>
          <dd>{user.lastLoginAt ? formatDate(user.lastLoginAt) : "Nunca"}</dd>
        </dl>
        <p>
          <Link to={`/panel/auditoria?entidad=app_user&id=${user.userId}`}>Ver los cambios a esta cuenta en la auditoría</Link>
        </p>
        {isMe && <p className={styles.muted}>No puedes cambiar el estado de tu propia cuenta. Pídeselo a otro administrador.</p>}
        {changingStatus && (
          <StatusForm
            key={user.status}
            user={user}
            etag={etag}
            onCancel={() => setChangingStatus(false)}
            onDone={async (error, success) => {
              const ok = await after("status")(error, success);
              if (ok) setChangingStatus(false);
              return ok;
            }}
          />
        )}
        <FeedbackAlert feedback={feedback} where="status" />
        <FeedbackAlert feedback={feedback} where="account" />
        {locked && (
          <UnlockButton userId={user.userId} onDone={(error) => after("account")(error, "Desbloqueamos la cuenta. Ya puede volver a ingresar.")} />
        )}
      </section>

      {/* La key reinicia cada formulario cuando el usuario cambia (por ejemplo, tras guardar o un 412) */}
      <RolesForm key={user.roles.join()} user={user} etag={etag} onDone={(error) => after("roles")(error, "Guardamos los roles.")}>
        <FeedbackAlert feedback={feedback} where="roles" />
      </RolesForm>
    </>
  );
}

function FeedbackAlert({ feedback, where }: { feedback: Feedback; where: Where }) {
  if (!feedback || feedback.where !== where) return null;
  return "problem" in feedback ? <ProblemAlert problem={feedback.problem} /> : <Alert tone={feedback.tone}>{feedback.text}</Alert>;
}

function UnlockButton({ userId, onDone }: { userId: string; onDone: (error: unknown) => Promise<boolean> }) {
  const [busy, setBusy] = useState(false);
  const unlock = async () => {
    setBusy(true);
    const { error } = await api.security.POST("/users/{userId}/unlock", { params: { path: { userId } } });
    await onDone(error);
    setBusy(false);
  };
  return (
    <Button variant="secondary" onClick={unlock} disabled={busy}>
      {busy ? "Desbloqueando…" : "Desbloquear la cuenta"}
    </Button>
  );
}

function RolesForm({
  user,
  etag,
  onDone,
  children,
}: {
  user: UserSummary;
  etag: string;
  onDone: (error: unknown) => Promise<boolean>;
  children: ReactNode;
}) {
  const roles = useRoles();
  const [selected, setSelected] = useState<string[]>(user.roles);
  const [busy, setBusy] = useState(false);
  const available = roles.data?.filter((role) => role.userType === user.userType) ?? [];
  const changed = selected.length !== user.roles.length || selected.some((role) => !user.roles.includes(role));

  const toggle = (code: string) =>
    setSelected((current) => (current.includes(code) ? current.filter((role) => role !== code) : [...current, code]));

  const save = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    const { error } = await api.security.PUT("/users/{userId}/roles", {
      params: { path: { userId: user.userId }, header: { "If-Match": etag } },
      body: { roles: selected },
    });
    const ok = await onDone(error);
    if (!ok) setSelected(user.roles);
    setBusy(false);
  };

  return (
    <section className={styles.panel} aria-labelledby="user-roles">
      <h2 id="user-roles">Roles</h2>
      {children}
      {roles.isError && <ProblemAlert problem={problemOf(roles.error)} />}
      <form onSubmit={save}>
        <fieldset className={styles.checks}>
          <legend>{user.userType === "internal" ? "Roles internos" : "Roles de cliente"}</legend>
          {available.map((role) => (
            <label key={role.code} className={styles.check}>
              <input type="checkbox" checked={selected.includes(role.code)} onChange={() => toggle(role.code)} />
              <span>
                {role.name}
                <small>{role.description}</small>
              </span>
            </label>
          ))}
        </fieldset>
        <div className={styles.actions}>
          <Button type="submit" disabled={busy || !changed}>
            {busy ? "Guardando…" : "Guardar los roles"}
          </Button>
          {changed && (
            <Button variant="ghost" onClick={() => setSelected(user.roles)}>
              Descartar
            </Button>
          )}
        </div>
      </form>
    </section>
  );
}

type Target = "active" | "suspended" | "inactive";

/** A qué estados se puede pasar: una cuenta sin activar solo a inactiva (invalid_status_change). */
function targetsFor(status: UserSummary["status"]): Target[] {
  if (status === "pending_activation") return ["inactive"];
  return (["active", "suspended", "inactive"] as Target[]).filter((target) => target !== status);
}

/** Cambiar el estado, dentro de la tarjeta de la cuenta: se abre con "Cambiar estado". */
function StatusForm({
  user,
  etag,
  onDone,
  onCancel,
}: {
  user: UserSummary;
  etag: string;
  onDone: (error: unknown, success: string) => Promise<boolean>;
  onCancel: () => void;
}) {
  const targets = targetsFor(user.status);
  const [status, setStatus] = useState<Target>(targets[0]);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const closesSessions = status === "suspended" || status === "inactive";

  const save = async (event: FormEvent) => {
    event.preventDefault();
    if (!reason.trim()) {
      setReasonError("Escribe el motivo: queda en el historial.");
      return;
    }
    setReasonError(undefined);
    setBusy(true);
    const { error } = await api.security.POST("/users/{userId}/status", {
      params: { path: { userId: user.userId }, header: { "If-Match": etag } },
      body: { status, reason: reason.trim() },
    });
    if (await onDone(error, `La cuenta quedó ${STATUS_LABEL[status].toLowerCase()}.`)) setReason("");
    setBusy(false);
  };

  return (
    <form onSubmit={save} noValidate aria-label="Cambiar el estado">
      <SelectField label="Pasar a" value={status} onChange={(event) => setStatus(event.target.value as Target)}>
        {targets.map((target) => (
          <option key={target} value={target}>
            {STATUS_LABEL[target]}
          </option>
        ))}
      </SelectField>
      <TextField
        label="Motivo"
        maxLength={150}
        value={reason}
        onChange={(event) => setReason(event.target.value)}
        hint="Hasta 150 caracteres. Queda en el historial y en la auditoría."
        error={reasonError}
      />
      {closesSessions && <Alert tone="info">Al {status === "suspended" ? "suspenderla" : "desactivarla"} se cierran todas sus sesiones.</Alert>}
      <Button type="submit" disabled={busy}>
        {busy ? "Cambiando…" : "Cambiar el estado"}
      </Button>{" "}
      <Button type="button" variant="ghost" onClick={onCancel}>
        Cancelar
      </Button>
    </form>
  );
}
