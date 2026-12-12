import { Link, useParams } from "react-router";

import { formatDate } from "../../account/queries";
import { problemOf } from "../../api/api";
import { Alert, ProblemAlert } from "../../components/ui";
import { useCoverageNames, useCustomer } from "../../customers/queries";
import { useSession } from "../../session/SessionProvider";
import { canManageAccounts } from "../access";
import { panelStyles as styles } from "../PanelLayout";
import { AccountPanel, BranchPanel } from "./CustomerControls";
import { activeBadge, placeOf } from "./CustomersPage";

/**
 * HU-CUS-001: un cliente con su agencia, su estado y sus incidencias. Los datos son solo lectura (CA3). El administrador
 * además suspende la cuenta (HU-CUS-006) y deshabilita la sucursal (HU-CUS-007).
 */
export function CustomerPage() {
  const { customerId = "" } = useParams();
  const customer = useCustomer(customerId);
  const names = useCoverageNames();
  const { session } = useSession();
  const isAdmin = session.status === "authenticated" && canManageAccounts(session.me);
  const data = customer.data;

  return (
    <>
      <p>
        <Link to="/panel/clientes">← Clientes</Link>
      </p>
      {customer.isPending && <p>Cargando…</p>}
      {customer.isError && <ProblemAlert problem={problemOf(customer.error)} />}
      {data && (
        <>
          <div className={styles.actions}>
            <h1>{data.businessName}</h1>
            {activeBadge(data)}
            {data.reservationsSuspended && <span className={`${styles.badge} ${styles.warn}`}>Reservas suspendidas</span>}
          </div>
          <Alert tone="info">Los datos vienen del ERP: si algo está mal, se corrige allá y llega en la próxima importación.</Alert>

          <section className={styles.panel} aria-labelledby="customer-data">
            <h2 id="customer-data">Datos</h2>
            <dl className={styles.facts}>
              <dt>Código</dt>
              <dd>{data.erpCode}</dd>
              <dt>Documento</dt>
              <dd>{data.taxId ?? "—"}</dd>
              <dt>Agencia</dt>
              <dd>{names.data?.agencies.get(data.agencyId) ?? `Agencia ${data.agencyId}`}</dd>
              <dt>Municipio y zona</dt>
              <dd>{placeOf(data)}</dd>
              <dt>Teléfono</dt>
              <dd>{data.phone ? <a href={`tel:${data.phone}`}>{data.phone}</a> : "—"}</dd>
              <dt>Correo</dt>
              <dd>{data.email ? <a href={`mailto:${data.email}`}>{data.email}</a> : "—"}</dd>
              <dt>Dirección</dt>
              <dd>{data.address ?? "—"}</dd>
              <dt>Ubicación</dt>
              <dd>{data.latitude != null ? `${data.latitude}, ${data.longitude}` : "Sin GPS"}</dd>
              <dt>Canal</dt>
              <dd>{data.salesChannel ?? "—"}</dd>
              <dt>Estado</dt>
              <dd>{data.active ? "Activo" : "Inactivo"}</dd>
              <dt>Última actualización del ERP</dt>
              <dd>{data.syncedAt ? formatDate(data.syncedAt) : "—"}</dd>
            </dl>
          </section>

          {data.branch && <BranchPanel customer={data} branch={data.branch} />}
          {isAdmin && <AccountPanel account={data.account} />}

          <section className={styles.panel} aria-labelledby="customer-incidents">
            <h2 id="customer-incidents">Incidencias</h2>
            <dl className={styles.facts}>
              <dt>Pedidos que no recibió</dt>
              <dd>{data.deliveryRejections}</dd>
              <dt>Cancelaciones por posible orden falsa</dt>
              <dd>{data.falseOrders}</dd>
            </dl>
          </section>
        </>
      )}
    </>
  );
}
