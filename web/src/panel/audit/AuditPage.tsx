import type { SecuritySchemas } from "@distrialdana/api-client";
import { useInfiniteQuery } from "@tanstack/react-query";
import type { FormEvent } from "react";
import { Link, useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { displayName, useUsersById } from "../users/queries";

type AuditEntry = SecuritySchemas["AuditEntry"];

const LIMIT = 20;

const MODULES = [
  { value: "security", label: "Seguridad" },
  { value: "locations", label: "Ubicaciones" },
];
const ENTITIES = [
  { value: "app_user", label: "Usuario" },
  { value: "agency", label: "Agencia" },
];
// Las acciones que se registran hoy; una nueva se ve con su código hasta que se agregue aquí
const ACTIONS: Record<string, string> = {
  "user.bootstrap_admin": "Creó el primer administrador",
  "user.status_change": "Cambió el estado",
  "user.unlock": "Desbloqueó la cuenta",
  "user_role.update": "Cambió los roles",
  "agency.create": "Creó la agencia",
  "agency.update": "Cambió la agencia",
  "agency_coverage.update": "Cambió la cobertura",
};

interface AuditFilters {
  module: string;
  entityName: string;
  entityId: string;
  userId: string;
}

function readFilters(params: URLSearchParams): AuditFilters {
  return {
    module: params.get("modulo") ?? "",
    entityName: params.get("entidad") ?? "",
    entityId: params.get("id") ?? "",
    userId: params.get("quien") ?? "",
  };
}

/** La auditoría: lo más nuevo primero, con filtros en la URL y "Ver más" (la API pagina con cursor). */
export function AuditPage() {
  const [params, setParams] = useSearchParams();
  const filters = readFilters(params);

  const audit = useInfiniteQuery({
    queryKey: ["admin", "audit", filters],
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.security.GET("/audit-log", {
        params: {
          query: {
            module: filters.module || undefined,
            entityName: filters.entityName || undefined,
            entityId: filters.entityId || undefined,
            userId: filters.userId || undefined,
            limit: LIMIT,
            after: pageParam,
          },
        },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });

  const entries = audit.data?.pages.flatMap((page) => page.items) ?? [];
  // Quien hizo el cambio y, si lo cambiado es una cuenta, esa cuenta: cada persona se pide una sola vez
  const peopleIds = [
    ...new Set(
      entries.flatMap((entry) => [entry.userId, entry.entityName === "app_user" ? entry.entityId : null]).filter((id): id is string => Boolean(id)),
    ),
  ];
  const people = useUsersById(peopleIds);
  const nameOf = (userId: string, fallback: string) => {
    const query = people[peopleIds.indexOf(userId)];
    if (query?.data) return displayName(query.data.user);
    return query?.isPending ? "Cargando…" : fallback;
  };
  const authorName = (userId: string | null | undefined) => (userId ? nameOf(userId, "Una cuenta") : "El sistema");

  const update = (changes: Record<string, string>) => {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value);
      else next.delete(key);
    }
    setParams(next);
  };

  const onSearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    update({ id: String(new FormData(event.currentTarget).get("id") ?? "").trim() });
  };

  const hasFilters = Object.values(filters).some(Boolean);

  return (
    <>
      <h1>Auditoría</h1>
      <div className={styles.panel}>
        <form className={styles.filters} onSubmit={onSearch} role="search">
          <SelectField label="Módulo" value={filters.module} onChange={(event) => update({ modulo: event.target.value })}>
            <option value="">Todos</option>
            {MODULES.map((module) => (
              <option key={module.value} value={module.value}>
                {module.label}
              </option>
            ))}
          </SelectField>
          <SelectField label="Qué" value={filters.entityName} onChange={(event) => update({ entidad: event.target.value })}>
            <option value="">Todo</option>
            {ENTITIES.map((entity) => (
              <option key={entity.value} value={entity.value}>
                {entity.label}
              </option>
            ))}
          </SelectField>
          <TextField key={filters.entityId} label="Id de lo que cambió" name="id" defaultValue={filters.entityId} />
          <div style={{ marginBottom: "var(--space-4)" }} className={styles.actions}>
            <Button type="submit">Filtrar</Button>
            {hasFilters && (
              <Button variant="ghost" onClick={() => setParams(new URLSearchParams())}>
                Quitar filtros
              </Button>
            )}
          </div>
        </form>
        {filters.userId && (
          <p className={styles.muted}>
            Solo los cambios que hizo {authorName(filters.userId)}.{" "}
            <Button variant="ghost" onClick={() => update({ quien: "" })}>
              Ver de todos
            </Button>
          </p>
        )}
      </div>

      {audit.isError && <ProblemAlert problem={problemOf(audit.error)} />}
      {audit.isPending && <p>Cargando…</p>}
      {audit.data && entries.length === 0 && <p className={styles.muted}>No hay cambios con esos filtros.</p>}
      {entries.length > 0 && (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Cuándo</th>
                <th scope="col">Quién</th>
                <th scope="col">Qué hizo</th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry, index) => (
                <tr key={`${entry.createdAt}-${entry.entityId}-${index}`}>
                  <td style={{ whiteSpace: "nowrap" }}>{formatDate(entry.createdAt)}</td>
                  <td>
                    {entry.userId ? (
                      <Link to={`/panel/usuarios/${entry.userId}`}>{authorName(entry.userId)}</Link>
                    ) : (
                      authorName(entry.userId)
                    )}
                  </td>
                  <td>
                    <AuditWhat entry={entry} nameOf={nameOf} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {audit.hasNextPage && (
        <div className={styles.pager}>
          <Button variant="secondary" onClick={() => void audit.fetchNextPage()} disabled={audit.isFetchingNextPage}>
            {audit.isFetchingNextPage ? "Cargando…" : "Ver más"}
          </Button>
        </div>
      )}
    </>
  );
}

function AuditWhat({ entry, nameOf }: { entry: AuditEntry; nameOf: (userId: string, fallback: string) => string }) {
  const entity = ENTITIES.find((item) => item.value === entry.entityName)?.label ?? entry.entityName;
  const target =
    entry.entityName === "app_user" ? (
      <Link to={`/panel/usuarios/${entry.entityId}`}>{nameOf(entry.entityId, entity.toLowerCase())}</Link>
    ) : (
      <>
        {entity.toLowerCase()} {entry.entityId}
      </>
    );
  const hasValues = entry.oldValues != null || entry.newValues != null;
  return (
    <>
      {ACTIONS[entry.action] ?? entry.action} · {target}
      {hasValues && (
        <details className={styles.diff}>
          <summary>Ver el antes y el después</summary>
          <pre>
            Antes: {JSON.stringify(entry.oldValues ?? null, null, 2)}
            {"\n"}Después: {JSON.stringify(entry.newValues ?? null, null, 2)}
          </pre>
        </details>
      )}
    </>
  );
}
