import type { SecuritySchemas } from "@distrialdana/api-client";
import { useInfiniteQuery, useQueries } from "@tanstack/react-query";
import type { FormEvent, ReactNode } from "react";
import { Link, useSearchParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import { useAgencies } from "../locations/queries";
import { panelStyles as styles } from "../PanelLayout";
import { displayName, useUsersById } from "../users/queries";
import { PickByName, type Option } from "./PickByName";

type AuditEntry = SecuritySchemas["AuditEntry"];

const LIMIT = 20;

const MODULES = [
  { value: "security", label: "Seguridad" },
  { value: "locations", label: "Ubicaciones" },
  { value: "catalog", label: "Catálogo" },
  { value: "customers", label: "Clientes" },
];
// Lo que se audita hoy. Usuario, agencia y producto se buscan por su nombre (HU-SEC-005 CA5)
const ENTITIES = [
  { value: "app_user", label: "Usuario" },
  { value: "agency", label: "Agencia" },
  { value: "product", label: "Producto" },
  { value: "presentation", label: "Presentación" },
  { value: "product_image", label: "Imagen de producto" },
  { value: "partner", label: "Aliado" },
  { value: "brand", label: "Marca" },
  { value: "category", label: "Categoría" },
  { value: "segment", label: "Segmento" },
  { value: "business_registration", label: "Registro de cliente" },
  { value: "business_registration_branch", label: "Sucursal de cliente" },
  { value: "business_change_request", label: "Cambio de un negocio" },
  { value: "erp_change", label: "Cambio para el ERP" },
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
  "agency_staff.update": "Cambió el personal",
  "category.create": "Creó la categoría",
  "category.update": "Cambió la categoría",
  "segment.create": "Creó el segmento",
  "segment.update": "Cambió el segmento",
  "partner.create": "Creó el aliado",
  "partner.update": "Cambió el aliado",
  "brand.create": "Creó la marca",
  "brand.update": "Cambió la marca",
  "product.create": "Creó el producto",
  "product.update": "Cambió el producto",
  "product.activate": "Activó el producto",
  "product.deactivate": "Desactivó el producto",
  "presentation.create": "Creó la presentación",
  "presentation.update": "Cambió la presentación",
  "product_image.add": "Agregó una imagen",
  "product_image.remove": "Quitó una imagen",
  "business_registration.approve": "Aprobó el registro",
  "business_registration.reject": "Rechazó el registro",
  "business_registration.send_to_credit": "Pasó el registro a cartera",
  "business_registration.update_contact": "Cambió el teléfono o el correo del negocio",
  "business_registration_branch.disable": "Deshabilitó la sucursal",
  "business_registration_branch.enable": "Habilitó la sucursal",
  "business_change.approve": "Aprobó el cambio del negocio",
  "business_change.reject": "Rechazó el cambio del negocio",
  "business_change.send_to_credit": "Pasó la sucursal nueva a cartera",
  "erp_change.mark_exported": "Marcó como cargado en el ERP",
};

interface AuditFilters {
  module: string;
  entityName: string;
  entityId: string;
  userId: string;
  from: string;
  to: string;
}

function readFilters(params: URLSearchParams): AuditFilters {
  return {
    module: params.get("modulo") ?? "",
    entityName: params.get("entidad") ?? "",
    entityId: params.get("id") ?? "",
    userId: params.get("quien") ?? "",
    from: params.get("desde") ?? "",
    to: params.get("hasta") ?? "",
  };
}

const entityLabel = (entityName: string) => ENTITIES.find((item) => item.value === entityName)?.label ?? entityName;

/** Las cuentas internas, que son las que hacen cambios, por nombre o correo. */
async function searchStaff(text: string): Promise<Option[]> {
  const { data, error } = await api.security.GET("/users", { params: { query: { q: text, size: 20 } } });
  if (!data) throw problemOf(error);
  return data.items
    .filter((user) => user.userType === "internal")
    .map((user) => ({ id: user.userId, label: displayName(user), detail: user.email }));
}

async function searchUsers(text: string): Promise<Option[]> {
  const { data, error } = await api.security.GET("/users", { params: { query: { q: text, size: 10 } } });
  if (!data) throw problemOf(error);
  return data.items.map((user) => ({ id: user.userId, label: displayName(user), detail: user.email }));
}

async function searchProducts(text: string): Promise<Option[]> {
  const { data, error } = await api.catalog.GET("/products", {
    params: { query: { q: text, size: 10, sort: "name,asc", includeInactive: true } },
  });
  if (!data) throw problemOf(error);
  return data.items.map((product) => ({ id: product.productId, label: product.name }));
}

/** El nombre de los productos que aparecen, cada uno pedido una sola vez. */
function useProductNames(productIds: string[]): Record<string, string | undefined> {
  const queries = useQueries({
    queries: productIds.map((productId) => ({
      queryKey: ["catalog", "admin", "product-name", productId],
      queryFn: async () => {
        const { data } = await api.catalog.GET("/products/{productId}", {
          params: { path: { productId }, query: { includeInactive: true } },
        });
        return data?.name ?? null;
      },
      staleTime: 5 * 60_000,
    })),
  });
  return Object.fromEntries(productIds.map((id, index) => [id, queries[index]?.data ?? undefined]));
}

/** La auditoría: lo más nuevo primero, con filtros en la URL y "Ver más" (la API pagina con cursor). */
export function AuditPage() {
  const [params, setParams] = useSearchParams();
  const filters = readFilters(params);
  const wrongDates = Boolean(filters.from && filters.to && filters.from > filters.to);

  const audit = useInfiniteQuery({
    queryKey: ["admin", "audit", filters],
    initialPageParam: undefined as string | undefined,
    enabled: !wrongDates,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.security.GET("/audit-log", {
        params: {
          query: {
            module: filters.module || undefined,
            entityName: filters.entityName || undefined,
            entityId: filters.entityId || undefined,
            userId: filters.userId || undefined,
            from: filters.from || undefined,
            to: filters.to || undefined,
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
  // Quien hizo el cambio y las cuentas cambiadas (también las de los filtros): cada persona se pide una sola vez
  const peopleIds = [
    ...new Set(
      [
        filters.userId,
        filters.entityName === "app_user" ? filters.entityId : "",
        ...entries.flatMap((entry) => [entry.userId, entry.entityName === "app_user" ? entry.entityId : null]),
      ].filter((id): id is string => Boolean(id)),
    ),
  ];
  const people = useUsersById(peopleIds);
  const nameOf = (userId: string, fallback: string) => {
    const query = people[peopleIds.indexOf(userId)];
    if (query?.data) return displayName(query.data.user);
    return query?.isPending ? "Cargando…" : fallback;
  };
  const authorName = (userId: string | null | undefined) => (userId ? nameOf(userId, "Una cuenta") : "El sistema");

  const agencies = useAgencies();
  const agencyName = (id: string) => agencies.data?.find((agency) => String(agency.agencyId) === id)?.name ?? undefined;
  const productIds = [
    ...new Set(
      [
        filters.entityName === "product" ? filters.entityId : "",
        ...entries.map((entry) => (entry.entityName === "product" ? entry.entityId : "")),
      ].filter(Boolean),
    ),
  ];
  const productNames = useProductNames(productIds);

  /** El nombre de lo que cambió, si se sabe; si no, su tipo y su id. */
  const targetName = (entityName: string, entityId: string): string => {
    let known: string | undefined;
    if (entityName === "app_user") known = nameOf(entityId, "");
    else if (entityName === "agency") known = agencyName(entityId);
    else if (entityName === "product") known = productNames[entityId];
    return known || `${entityLabel(entityName).toLowerCase()} ${entityId}`;
  };

  const update = (changes: Record<string, string>) => {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value);
      else next.delete(key);
    }
    setParams(next);
  };

  const onDates = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    update({ desde: String(form.get("desde") ?? ""), hasta: String(form.get("hasta") ?? "") });
  };

  const hasFilters = Object.values(filters).some(Boolean);

  const searchAgencies = (text: string): Promise<Option[]> =>
    Promise.resolve(
      (agencies.data ?? [])
        .filter((agency) => (agency.name ?? "").toLowerCase().includes(text.toLowerCase()))
        .map((agency) => ({ id: String(agency.agencyId), label: agency.name ?? String(agency.agencyId) })),
    );
  // Qué se busca por nombre según el tipo escogido
  const targetSearch =
    filters.entityName === "app_user"
      ? { label: "Buscar el usuario", search: searchUsers }
      : filters.entityName === "agency"
        ? { label: "Buscar la agencia", search: searchAgencies }
        : filters.entityName === "product"
          ? { label: "Buscar el producto", search: searchProducts }
          : null;

  return (
    <>
      <h1>Auditoría</h1>
      <div className={styles.panel}>
        {(filters.userId || filters.entityId) && (
          <ul className={styles.chips} aria-label="Filtros aplicados">
            {filters.userId && (
              <Chip onRemove={() => update({ quien: "" })} removeLabel="Ver los cambios de todos">
                Cambios de {authorName(filters.userId)}
              </Chip>
            )}
            {filters.entityId && (
              <Chip onRemove={() => update({ id: "" })} removeLabel="Quitar lo que cambió">
                Cambios a {targetName(filters.entityName, filters.entityId)}
              </Chip>
            )}
          </ul>
        )}
        <div className={styles.filters}>
          <SelectField label="Módulo" value={filters.module} onChange={(event) => update({ modulo: event.target.value })}>
            <option value="">Todos</option>
            {MODULES.map((module) => (
              <option key={module.value} value={module.value}>
                {module.label}
              </option>
            ))}
          </SelectField>
          <SelectField label="Qué cambió" value={filters.entityName} onChange={(event) => update({ entidad: event.target.value, id: "" })}>
            <option value="">Todo</option>
            {ENTITIES.map((entity) => (
              <option key={entity.value} value={entity.value}>
                {entity.label}
              </option>
            ))}
          </SelectField>
          {targetSearch && !filters.entityId && (
            <PickByName
              key={filters.entityName}
              label={targetSearch.label}
              queryKey={["admin", "audit", "pick", filters.entityName]}
              search={targetSearch.search}
              onPick={(option) => update({ id: option.id })}
            />
          )}
          {!filters.userId && (
            <PickByName
              label="Quién hizo el cambio"
              queryKey={["admin", "audit", "pick", "staff"]}
              search={searchStaff}
              onPick={(option) => update({ quien: option.id })}
            />
          )}
        </div>
        <form className={styles.filters} onSubmit={onDates} aria-label="Fechas">
          <TextField key={`desde-${filters.from}`} label="Desde" type="date" name="desde" defaultValue={filters.from} />
          <TextField key={`hasta-${filters.to}`} label="Hasta" type="date" name="hasta" defaultValue={filters.to} />
          <div style={{ marginBottom: "var(--space-4)" }} className={styles.actions}>
            <Button type="submit" variant="secondary">
              Filtrar por fechas
            </Button>
            {hasFilters && (
              <Button variant="ghost" onClick={() => setParams(new URLSearchParams())}>
                Quitar filtros
              </Button>
            )}
          </div>
        </form>
      </div>

      {wrongDates && (
        <ProblemAlert
          problem={{ status: 400, code: "invalid_date_range", title: "Las fechas no cuadran", detail: "\"Desde\" debe ser anterior o igual a \"Hasta\"." }}
        />
      )}
      {audit.isError && <ProblemAlert problem={problemOf(audit.error)} />}
      {!wrongDates && audit.isPending && <p>Cargando…</p>}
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
                    <AuditWhat entry={entry} name={targetName(entry.entityName, entry.entityId)} />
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

function Chip({ children, onRemove, removeLabel }: { children: ReactNode; onRemove: () => void; removeLabel: string }) {
  return (
    <li>
      <span>{children}</span>
      <Button variant="ghost" onClick={onRemove} aria-label={removeLabel}>
        ✕
      </Button>
    </li>
  );
}

/** Adónde lleva lo que cambió, si tiene una pantalla. */
function linkTo(entry: AuditEntry): string | null {
  switch (entry.entityName) {
    case "app_user":
      return `/panel/usuarios/${entry.entityId}`;
    case "agency":
      return `/panel/ubicaciones/${entry.entityId}`;
    case "product":
      return `/panel/catalogo/productos/${entry.entityId}`;
    case "business_registration":
      return `/panel/clientes/registros/${entry.entityId}`;
    case "business_change_request":
      return `/panel/clientes/registros/cambios/${entry.entityId}`;
    default:
      return null;
  }
}

function AuditWhat({ entry, name }: { entry: AuditEntry; name: string }) {
  const to = linkTo(entry);
  const hasValues = entry.oldValues != null || entry.newValues != null;
  return (
    <>
      {ACTIONS[entry.action] ?? entry.action} · {to ? <Link to={to}>{name}</Link> : name}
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
