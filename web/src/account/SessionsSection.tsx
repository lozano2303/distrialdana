import type { Problem } from "@distrialdana/api-client";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { api, problemOf, tokens } from "../api/api";
import { Alert, Button, ProblemAlert, TextField } from "../components/ui";
import { useSession } from "../session/SessionProvider";
import { AccountSection, accountStyles as styles } from "./AccountPage";
import { accountKeys, formatDate, useMySessions, type Session } from "./queries";

/** Lo que se va a cerrar mientras se confirma la contraseña. */
type Closing = { kind: "one"; sessionId: string } | { kind: "all" };

/** El token de reautenticación y hasta cuándo sirve (2 minutos, con un margen). */
type Reauth = { token: string; until: number };

const REAUTH_HEADER = "X-Reauth-Token";

/** Si el token de reautenticación todavía sirve. Solo se llama al hacer clic, nunca al pintar. */
function stillValid(reauth: Reauth): boolean {
  return reauth.until > Date.now();
}

/**
 * HU-SEC-004: ver dónde está abierta mi cuenta y cerrar las sesiones de los otros dispositivos. Cerrar pide la
 * contraseña otra vez (CA5, ADR-006); el token que da sirve 2 minutos para cerrar varias seguidas. Una cuenta que solo
 * entra con Google no tiene contraseña que confirmar.
 */
export function SessionsSection() {
  const queryClient = useQueryClient();
  const { session } = useSession();
  const hasPassword = session.me?.hasPassword ?? true;
  const sessions = useMySessions();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [asking, setAsking] = useState<Closing | null>(null);
  const [reauth, setReauth] = useState<Reauth | null>(null);

  const refresh = () => queryClient.invalidateQueries({ queryKey: accountKeys.sessions });

  const close = useMutation({
    mutationFn: async ({ closing, token }: { closing: Closing; token: string | null }) => {
      const headers = token ? { [REAUTH_HEADER]: token } : undefined;
      const { error } =
        closing.kind === "one"
          ? await api.security.DELETE("/me/sessions/{sessionId}", { params: { path: { sessionId: closing.sessionId } }, headers })
          : await api.security.POST("/me/sessions/revoke-all", { headers });
      if (error) throw error;
    },
    onMutate: () => {
      setProblem(null);
      setNotice(null);
    },
    onSuccess: (_, { closing }) => {
      setAsking(null);
      setNotice(closing.kind === "one" ? "Cerramos esa sesión." : "Cerramos todas tus otras sesiones.");
    },
    onError: (error, { closing }) => {
      const found = problemOf(error);
      if (found.code === "reauthentication_required") {
        // Venció o no sirve: se pide la contraseña otra vez
        setReauth(null);
        setAsking(closing);
        return;
      }
      setProblem(found);
    },
    onSettled: (_, __, { closing }) => {
      if (closing.kind === "all") setConfirming(false);
      return refresh();
    },
  });

  const confirm = useMutation({
    mutationFn: async (password: string) => {
      const { data, error } = await api.security.POST("/auth/reauthenticate", { body: { password, purpose: "sessions" } });
      if (!data) throw error;
      return data;
    },
    onMutate: () => setProblem(null),
    onSuccess: (data) => {
      const next = { token: data.reauthToken, until: Date.now() + (data.expiresIn - 10) * 1000 };
      setReauth(next);
      if (asking) close.mutate({ closing: asking, token: next.token });
    },
    onError: (error) => {
      const found = problemOf(error);
      // El intento que bloqueó la cuenta cerró esta sesión (HU-SEC-004 CA6): RequireSession lleva a ingresar con el aviso
      if (found.code === "session_closed") {
        tokens.endSession("reauth_failed");
        return;
      }
      setProblem(found);
    },
  });

  /** Cierra si no hace falta la contraseña o ya se confirmó hace poco; si no, la pide. */
  const request = (closing: Closing) => {
    if (!hasPassword) {
      close.mutate({ closing, token: null });
    } else if (reauth && stillValid(reauth)) {
      close.mutate({ closing, token: reauth.token });
    } else {
      setProblem(null);
      setNotice(null);
      setAsking(closing);
    }
  };

  const others = sessions.data?.filter((item) => !item.current) ?? [];
  const busyWith = close.isPending ? close.variables.closing : null;

  return (
    <AccountSection title="Sesiones abiertas" lead="Los dispositivos donde tu cuenta sigue abierta. Si no reconoces uno, ciérralo y cambia la contraseña.">
      {notice && <Alert tone="success">{notice}</Alert>}
      <ProblemAlert problem={problem} />
      {asking && (
        <ConfirmPassword
          busy={confirm.isPending || close.isPending}
          onConfirm={(password) => confirm.mutate(password)}
          onCancel={() => {
            setAsking(null);
            setConfirming(false);
            setProblem(null);
          }}
        />
      )}
      {sessions.isPending && <p>Cargando…</p>}
      {sessions.isError && <ProblemAlert problem={problemOf(sessions.error)} />}
      {sessions.data && (
        <>
          <ul className={styles.sessions}>
            {sessions.data.map((item) => (
              <SessionItem
                key={item.sessionId}
                session={item}
                busy={busyWith?.kind === "one" && busyWith.sessionId === item.sessionId}
                onRevoke={() => request({ kind: "one", sessionId: item.sessionId })}
              />
            ))}
          </ul>
          {others.length > 0 &&
            (confirming ? (
              <div className={styles.actions} role="group" aria-label="Confirmar">
                <span>¿Cerrar las {others.length} sesiones de los otros dispositivos?</span>
                <Button onClick={() => request({ kind: "all" })} disabled={busyWith?.kind === "all"}>
                  {busyWith?.kind === "all" ? "Cerrando…" : "Sí, cerrarlas"}
                </Button>
                <Button variant="ghost" onClick={() => setConfirming(false)}>
                  Cancelar
                </Button>
              </div>
            ) : (
              <Button variant="secondary" onClick={() => setConfirming(true)}>
                Cerrar todas las demás
              </Button>
            ))}
          {others.length === 0 && <p className={styles.sectionLead}>Tu cuenta solo está abierta en este dispositivo.</p>}
        </>
      )}
    </AccountSection>
  );
}

/** Pide la contraseña antes de cerrar sesiones. Una equivocada cuenta para el bloqueo, como al ingresar. */
function ConfirmPassword({ busy, onConfirm, onCancel }: { busy: boolean; onConfirm: (password: string) => void; onCancel: () => void }) {
  const [password, setPassword] = useState("");
  return (
    <form
      className={styles.form}
      aria-label="Confirmar la contraseña"
      onSubmit={(event) => {
        event.preventDefault();
        if (password) onConfirm(password);
      }}
    >
      <p className={styles.sectionLead}>Para cerrar sesiones, escribe otra vez tu contraseña.</p>
      <TextField
        label="Tu contraseña"
        type="password"
        autoComplete="current-password"
        autoFocus
        value={password}
        onChange={(event) => setPassword(event.target.value)}
      />
      <div className={styles.actions}>
        <Button type="submit" disabled={busy || !password}>
          {busy ? "Confirmando…" : "Confirmar y cerrar"}
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancelar
        </Button>
      </div>
    </form>
  );
}

function SessionItem({ session, busy, onRevoke }: { session: Session; busy: boolean; onRevoke: () => void }) {
  const device = session.device || "Dispositivo sin nombre";
  return (
    <li className={`${styles.session} ${session.current ? styles.sessionCurrent : ""}`}>
      <div>
        <p className={styles.sessionDevice}>
          {device}
          {session.current && <span className={styles.badge}>Este dispositivo</span>}
        </p>
        <p className={styles.sessionMeta}>
          {session.approximateIp && <>IP {session.approximateIp} · </>}
          Abierta el {formatDate(session.createdAt)} · Vence el {formatDate(session.expiresAt)}
        </p>
      </div>
      {!session.current && (
        <Button variant="secondary" onClick={onRevoke} disabled={busy} aria-label={`Cerrar la sesión de ${device}`}>
          {busy ? "Cerrando…" : "Cerrar"}
        </Button>
      )}
    </li>
  );
}
