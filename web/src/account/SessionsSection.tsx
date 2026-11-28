import type { Problem } from "@distrialdana/api-client";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { api, problemOf } from "../api/api";
import { Alert, Button, ProblemAlert } from "../components/ui";
import { AccountSection, accountStyles as styles } from "./AccountPage";
import { accountKeys, formatDate, useMySessions, type Session } from "./queries";

/** HU-SEC-004: ver dónde está abierta mi cuenta y cerrar las sesiones de los otros dispositivos. */
export function SessionsSection() {
  const queryClient = useQueryClient();
  const sessions = useMySessions();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);

  const refresh = () => queryClient.invalidateQueries({ queryKey: accountKeys.sessions });
  const fail = (error: unknown) => setProblem(problemOf(error));

  const revokeOne = useMutation({
    mutationFn: async (sessionId: string) => {
      const { error } = await api.security.DELETE("/me/sessions/{sessionId}", { params: { path: { sessionId } } });
      if (error) throw error;
    },
    onMutate: () => {
      setProblem(null);
      setNotice(null);
    },
    onSuccess: () => setNotice("Cerramos esa sesión."),
    onError: fail,
    onSettled: refresh,
  });

  const revokeAll = useMutation({
    mutationFn: async () => {
      const { error } = await api.security.POST("/me/sessions/revoke-all");
      if (error) throw error;
    },
    onMutate: () => {
      setProblem(null);
      setNotice(null);
    },
    onSuccess: () => setNotice("Cerramos todas tus otras sesiones."),
    onError: fail,
    onSettled: () => {
      setConfirming(false);
      return refresh();
    },
  });

  const others = sessions.data?.filter((session) => !session.current) ?? [];

  return (
    <AccountSection title="Sesiones abiertas" lead="Los dispositivos donde tu cuenta sigue abierta. Si no reconoces uno, ciérralo y cambia la contraseña.">
      {notice && <Alert tone="success">{notice}</Alert>}
      <ProblemAlert problem={problem} />
      {sessions.isPending && <p>Cargando…</p>}
      {sessions.isError && <ProblemAlert problem={problemOf(sessions.error)} />}
      {sessions.data && (
        <>
          <ul className={styles.sessions}>
            {sessions.data.map((session) => (
              <SessionItem
                key={session.sessionId}
                session={session}
                busy={revokeOne.isPending && revokeOne.variables === session.sessionId}
                onRevoke={() => revokeOne.mutate(session.sessionId)}
              />
            ))}
          </ul>
          {others.length > 0 &&
            (confirming ? (
              <div className={styles.actions} role="group" aria-label="Confirmar">
                <span>¿Cerrar las {others.length} sesiones de los otros dispositivos?</span>
                <Button onClick={() => revokeAll.mutate()} disabled={revokeAll.isPending}>
                  {revokeAll.isPending ? "Cerrando…" : "Sí, cerrarlas"}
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
