import type { FormEvent } from "react";
import { Link, useSearchParams } from "react-router";

import { problemOf } from "../../api/api";
import { Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import { useCoverageNames, useCustomers, type CustomerFilters, type ErpCustomer } from "../../customers/queries";
import { panelStyles as styles } from "../PanelLayout";

const SORTS = [
  { value: "", label: "Nombre (A a Z)" },
  { value: "businessName,desc", label: "Nombre (Z a A)" },
  { value: "erpCode,asc", label: "Código" },
];

/** Lee los filtros de la URL: así la búsqueda se puede recargar y compartir. */
function readFilters(params: URLSearchParams): CustomerFilters {
  return {
    q: params.get("q") ?? "",
    agencyId: params.get("agencia") ?? "",
    active: params.get("estado") === "activos" ? "true" : params.get("estado") === "inactivos" ? "false" : "",
    sort: params.get("orden") ?? "",
    page: Math.max(0, Number(params.get("pagina") ?? "1") - 1) || 0,
  };
}

export function activeBadge(customer: Pick<ErpCustomer, "active">) {
  return customer.active ? (
    <span className={`${styles.badge} ${styles.active}`}>Activo</span>
  ) : (
    <span className={`${styles.badge} ${styles.neutral}`}>Inactivo</span>
  );
}

/** El municipio y la zona en una sola línea. */
export function placeOf(customer: Pick<ErpCustomer, "municipalityName" | "zone">) {
  return [customer.municipalityName, customer.zone].filter(Boolean).join(" · ") || "—";
}

/** HU-CUS-001: buscar clientes con su agencia y su estado. Solo lectura: los datos vienen del ERP. */
export function CustomersPage() {
  const [params, setParams] = useSearchParams();
  const filters = readFilters(params);
  const customers = useCustomers(filters);
  const names = useCoverageNames();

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

  const info = customers.data?.page;
  return (
    <>
      <h1>Clientes</h1>
      <p className={styles.muted}>Los datos vienen del ERP: aquí se consultan, no se cambian.</p>
      <div className={styles.panel}>
        <form className={styles.filters} onSubmit={onSearch} role="search">
          {/* La key lo reinicia si la URL cambia (atrás, adelante) */}
          <TextField key={filters.q} label="Buscar por nombre, código o documento" type="search" name="q" maxLength={100} defaultValue={filters.q} />
          <SelectField label="Agencia" value={filters.agencyId} onChange={(event) => update({ agencia: event.target.value })}>
            <option value="">Todas</option>
            {[...(names.data?.agencies ?? new Map<number, string>())].map(([id, name]) => (
              <option key={id} value={id}>
                {name}
              </option>
            ))}
          </SelectField>
          <SelectField label="Estado" value={params.get("estado") ?? ""} onChange={(event) => update({ estado: event.target.value })}>
            <option value="">Todos</option>
            <option value="activos">Activos</option>
            <option value="inactivos">Inactivos</option>
          </SelectField>
          <SelectField label="Orden" value={filters.sort} onChange={(event) => update({ orden: event.target.value })}>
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

      {customers.isError && <ProblemAlert problem={problemOf(customers.error)} />}
      {customers.isPending && <p>Cargando…</p>}
      {customers.data && (
        <>
          <p className={styles.muted} aria-live="polite">
            {info?.totalElements === 1 ? "1 cliente" : `${info?.totalElements ?? 0} clientes`}
          </p>
          {customers.data.items.length > 0 && (
            <div className={styles.tableWrap}>
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th scope="col">Código</th>
                    <th scope="col">Negocio</th>
                    <th scope="col">Agencia</th>
                    <th scope="col">Municipio y zona</th>
                    <th scope="col">Estado</th>
                    <th scope="col">
                      <span className="visually-hidden">Ficha</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {customers.data.items.map((customer) => (
                    <tr key={customer.customerId}>
                      <td className={styles.nowrap}>{customer.erpCode}</td>
                      <td>
                        <Link to={`/panel/clientes/${customer.customerId}`}>{customer.businessName}</Link>
                      </td>
                      <td>{names.data?.agencies.get(customer.agencyId) ?? `Agencia ${customer.agencyId}`}</td>
                      <td>{placeOf(customer)}</td>
                      <td>{activeBadge(customer)}</td>
                      <td className={styles.nowrap}>
                        <Link to={`/panel/clientes/${customer.customerId}`} aria-label={`Ver la ficha de ${customer.businessName}`}>
                          Ver ficha
                        </Link>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {info && info.totalPages > 1 && (
            <nav className={styles.pager} aria-label="Páginas">
              <Button variant="secondary" disabled={info.number === 0} onClick={() => update({ pagina: String(info.number) })}>
                Anterior
              </Button>
              <span>
                Página {info.number + 1} de {info.totalPages}
              </span>
              <Button
                variant="secondary"
                disabled={info.number + 1 >= info.totalPages}
                onClick={() => update({ pagina: String(info.number + 2) })}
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
