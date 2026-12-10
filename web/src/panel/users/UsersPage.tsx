import { useEffect, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router";

import { problemOf } from "../../api/api";
import { formatDate } from "../../account/queries";
import { Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import { STATUS_LABEL } from "../access";
import { panelStyles as styles } from "../PanelLayout";
import { displayName, useRoles, useUsers, type UserFilters, type UserSummary } from "./queries";

const SORTS = [
  { value: "", label: "Más nuevos primero" },
  { value: "createdAt,asc", label: "Más antiguos primero" },
  { value: "email,asc", label: "Correo (A a Z)" },
  { value: "lastLoginAt,desc", label: "Último ingreso" },
];

/** Lee los filtros de la URL: así la búsqueda se puede recargar y compartir. */
function readFilters(params: URLSearchParams): UserFilters {
  return {
    q: params.get("q") ?? "",
    status: (params.get("estado") as UserSummary["status"] | null) ?? undefined,
    role: params.get("rol") ?? "",
    sort: params.get("orden") ?? "",
    page: Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0,
  };
}

/** HU-SEC-005: buscar usuarios para asignar roles, cambiar el estado o desbloquear. */
export function UsersPage() {
  const [params, setParams] = useSearchParams();
  const filters = readFilters(params);
  const users = useUsers(filters);
  const roles = useRoles();

  const update = (changes: Record<string, string>) => {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value);
      else next.delete(key);
    }
    if (!("pagina" in changes)) next.delete("pagina");
    setParams(next);
  };

  const onSearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    update({ q: String(new FormData(event.currentTarget).get("q") ?? "").trim() });
  };

  const roleName = (code: string) => roles.data?.find((role) => role.code === code)?.name ?? code;
  const page = users.data?.page;

  return (
    <>
      <h1>Usuarios</h1>
      <div className={styles.panel}>
        <form className={styles.filters} onSubmit={onSearch} role="search">
          {/* La key lo reinicia si la URL cambia (atrás, adelante) */}
          <TextField key={filters.q} label="Buscar por correo o nombre" type="search" name="q" defaultValue={filters.q} />
          <SelectField label="Estado" value={filters.status ?? ""} onChange={(event) => update({ estado: event.target.value })}>
            <option value="">Todos</option>
            {Object.entries(STATUS_LABEL).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </SelectField>
          <SelectField label="Rol" value={filters.role ?? ""} onChange={(event) => update({ rol: event.target.value })}>
            <option value="">Todos</option>
            {roles.data?.map((role) => (
              <option key={role.code} value={role.code}>
                {role.name}
              </option>
            ))}
          </SelectField>
          <SelectField label="Orden" value={filters.sort ?? ""} onChange={(event) => update({ orden: event.target.value })}>
            {SORTS.map((sort) => (
              <option key={sort.value} value={sort.value}>
                {sort.label}
              </option>
            ))}
          </SelectField>
          <div style={{ marginBottom: "var(--space-4)" }}>
            <Button type="submit">Buscar</Button>
          </div>
        </form>
      </div>

      {users.isError && <ProblemAlert problem={problemOf(users.error)} />}
      {users.isPending && <p>Cargando…</p>}
      {users.data && (
        <>
          <p className={styles.muted} aria-live="polite">
            {page?.totalElements === 1 ? "1 usuario" : `${page?.totalElements ?? 0} usuarios`}
          </p>
          {users.data.items.length > 0 && (
            <div className={styles.tableWrap}>
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th scope="col">Usuario</th>
                    <th scope="col">Tipo</th>
                    <th scope="col">Estado</th>
                    <th scope="col">Roles</th>
                    <th scope="col">Último ingreso</th>
                  </tr>
                </thead>
                <tbody>
                  {users.data.items.map((user) => (
                    <tr key={user.userId}>
                      <td className={styles.email}>
                        <Link to={`/panel/usuarios/${user.userId}`}>{displayName(user)}</Link>
                        {displayName(user) !== user.email && (
                          <>
                            <br />
                            <small className={styles.muted}>{user.email}</small>
                          </>
                        )}
                      </td>
                      <td className={styles.nowrap}>{user.userType === "internal" ? "Interna" : "Cliente"}</td>
                      <td>
                        <StatusBadge status={user.status} /> <LockBadge lockedUntil={user.lockedUntil} />
                      </td>
                      <td>{user.roles.length ? user.roles.map(roleName).join(", ") : "—"}</td>
                      <td>{user.lastLoginAt ? formatDate(user.lastLoginAt) : "Nunca"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {page && page.totalPages > 1 && (
            <nav className={styles.pager} aria-label="Páginas">
              <Button variant="secondary" disabled={page.number === 0} onClick={() => update({ pagina: String(page.number) })}>
                Anterior
              </Button>
              <span>
                Página {page.number + 1} de {page.totalPages}
              </span>
              <Button
                variant="secondary"
                disabled={page.number + 1 >= page.totalPages}
                onClick={() => update({ pagina: String(page.number + 2) })}
              >
                Siguiente
              </Button>
            </nav>
          )}
        </>
      )}
    </>
  );
}

export function StatusBadge({ status }: { status: UserSummary["status"] }) {
  const tone = status === "active" ? styles.active : status === "locked" || status === "suspended" ? styles.warn : styles.neutral;
  return <span className={`${styles.badge} ${tone}`}>{STATUS_LABEL[status] ?? status}</span>;
}

const timeFormat = new Intl.DateTimeFormat("es-CO", { hour: "numeric", minute: "2-digit" });

/**
 * El bloqueo por intentos fallidos mientras esté vigente; null si no hay o ya venció. No es un estado (la cuenta sigue
 * activa), así que se calcula al momento y se actualiza solo al vencer (HU-SEC-005 CA4).
 */
export function useLockedUntil(lockedUntil?: string | null): Date | null {
  const until = lockedUntil ? Date.parse(lockedUntil) : 0;
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!until) return;
    // Vuelve a mirar la hora al recibir otro bloqueo y justo cuando venza
    const timer = setTimeout(() => setNow(Date.now()), Math.min(Math.max(until - Date.now(), 0) + 250, 2_147_483_647));
    return () => clearTimeout(timer);
  }, [until]);
  return until > now ? new Date(until) : null;
}

/** "Bloqueada hasta las 3:40 p. m.", o con la fecha si no es hoy. */
export function LockBadge({ lockedUntil }: { lockedUntil?: string | null }) {
  const until = useLockedUntil(lockedUntil);
  if (!until) return null;
  const today = until.toDateString() === new Date().toDateString();
  return (
    <span className={`${styles.badge} ${styles.warn}`}>
      {today ? `Bloqueada hasta las ${timeFormat.format(until)}` : `Bloqueada hasta el ${formatDate(until.toISOString())}`}
    </span>
  );
}
