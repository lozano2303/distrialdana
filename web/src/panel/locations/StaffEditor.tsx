import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";

import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { displayName, useRoles, useUsers } from "../users/queries";
import { locationKeys, useAgencyStaff, type StaffMember } from "./queries";

/**
 * Q-054: el administrador escoge quién trabaja en la agencia. A ellos les llegan los avisos de los clientes de la
 * agencia según su rol; quien no está en ninguna agencia los recibe de todas.
 */
export function StaffEditor({ agencyId }: { agencyId: number }) {
  const staff = useAgencyStaff(agencyId);
  return (
    <section className={styles.panel} aria-labelledby="agency-staff">
      <h2 id="agency-staff">Personal de la agencia</h2>
      <p className={styles.muted}>
        A ellos les llegan los avisos de los clientes de esta agencia, según su rol. Quien no está en ninguna agencia los
        recibe de todas. Cada persona está en una sola: si la agregas aquí, sale de la otra.
      </p>
      {staff.isPending && <p>Cargando…</p>}
      {staff.isError && <ProblemAlert problem={problemOf(staff.error)} />}
      {staff.data && <Editor agencyId={agencyId} initial={staff.data} />}
    </section>
  );
}

function Editor({ agencyId, initial }: { agencyId: number; initial: StaffMember[] }) {
  const queryClient = useQueryClient();
  const roles = useRoles();
  const [selected, setSelected] = useState<StaffMember[]>(initial);
  const [q, setQ] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [saved, setSaved] = useState(false);
  const found = useUsers({ q, status: "active", page: 0 }, q !== "");

  const roleName = (code: string) => roles.data?.find((role) => role.code === code)?.name ?? code;
  const nameOf = (member: StaffMember) => member.name || member.email;
  const chosen = new Set(selected.map((member) => member.userId));
  const candidates = q
    ? (found.data?.items ?? []).filter((user) => user.userType === "internal" && !chosen.has(user.userId))
    : [];
  const changed =
    selected.length !== initial.length || selected.some((member) => !initial.some((before) => before.userId === member.userId));

  const onSearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setQ(String(new FormData(event.currentTarget).get("q") ?? "").trim());
  };

  const save = async () => {
    setProblem(null);
    setSaved(false);
    setBusy(true);
    const { error, response } = await api.locations.PUT("/agencies/{agencyId}/staff", {
      params: { path: { agencyId } },
      body: { userIds: selected.map((member) => member.userId) },
    });
    setBusy(false);
    if (!response.ok) {
      setProblem(problemOf(error));
      return;
    }
    setSaved(true);
    await queryClient.invalidateQueries({ queryKey: locationKeys.staff(agencyId) });
  };

  return (
    <>
      {selected.length === 0 ? (
        <p className={styles.muted}>Todavía nadie trabaja en esta agencia.</p>
      ) : (
        <ul className={styles.coverage} aria-label="Personal de la agencia">
          {selected.map((member) => (
            <li key={member.userId}>
              <span>
                {nameOf(member)}
                {member.roles.length > 0 && <span className={styles.muted}> · {member.roles.map(roleName).join(", ")}</span>}
              </span>{" "}
              <Button
                variant="ghost"
                aria-label={`Quitar a ${nameOf(member)}`}
                onClick={() => setSelected((current) => current.filter((other) => other.userId !== member.userId))}
              >
                Quitar
              </Button>
            </li>
          ))}
        </ul>
      )}

      <form className={styles.filters} onSubmit={onSearch} role="search">
        <TextField label="Buscar personal por correo o nombre" type="search" name="q" />
        <div style={{ marginBottom: "var(--space-4)" }}>
          <Button type="submit" variant="secondary">
            Buscar
          </Button>
        </div>
      </form>
      {q && found.data && candidates.length === 0 && <p className={styles.muted}>No hay cuentas del personal con esa búsqueda.</p>}
      {candidates.length > 0 && (
        <ul className={styles.coverage} aria-label="Resultados">
          {candidates.map((user) => (
            <li key={user.userId}>
              <span>
                {displayName(user)}
                <span className={styles.muted}> · {user.email}</span>
              </span>{" "}
              <Button
                variant="secondary"
                aria-label={`Agregar a ${displayName(user)}`}
                onClick={() =>
                  setSelected((current) => [
                    ...current,
                    { userId: user.userId, email: user.email, name: displayName(user), roles: user.roles },
                  ])
                }
              >
                Agregar
              </Button>
            </li>
          ))}
        </ul>
      )}

      {saved && <Alert tone="success">Guardamos el personal de la agencia.</Alert>}
      <ProblemAlert problem={problem} />
      <div className={styles.actions}>
        <Button onClick={save} disabled={busy || !changed}>
          Guardar el personal
        </Button>
        {changed && (
          <Button variant="ghost" onClick={() => setSelected(initial)} disabled={busy}>
            Deshacer
          </Button>
        )}
      </div>
    </>
  );
}
