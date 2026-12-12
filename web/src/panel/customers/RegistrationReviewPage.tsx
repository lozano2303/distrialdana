import { useState } from "react";
import { Link, useParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert, SelectField, TextField } from "../../components/ui";
import styles from "../../customers/Business.module.css";
import { statusBadge } from "../../customers/MyBusinessPage";
import { useCoverageNames, useRegistration, type RegistrationReview } from "../../customers/queries";
import { useSession } from "../../session/SessionProvider";
import { hasAnyRole } from "../access";
import { panelStyles } from "../PanelLayout";
import { CHANGE_TYPE_LABEL, useBusinessChangeList } from "./changeQueries";
import { ErpCustomerOptions, ErpFacts, RejectPanel, useReviewAction } from "./reviewParts";

const FIELD_LABEL: Record<string, string> = {
  address: "dirección",
  neighborhood: "barrio",
  phone: "teléfono",
  email: "correo",
  latitude: "ubicación",
  longitude: "ubicación",
};

/** Lo que cambió, sin repetir "ubicación" por latitud y longitud. */
function describeChanges(fields: string[] | undefined): string {
  const labels = [...new Set((fields ?? []).map((field) => FIELD_LABEL[field] ?? field))];
  return labels.length ? `Cambia: ${labels.join(", ")}.` : "Sin cambios frente al ERP.";
}

const NEW = "__new__";

/**
 * HU-CUS-002 CA5 a CA7 y CA9: el registro al lado de los clientes del ERP con el mismo documento, con la coincidencia ya
 * escogida y lo que cambió. Se aprueba con un solo botón; si el negocio no está en el ERP, pasa a cartera.
 */
export function RegistrationReviewPage() {
  const { registrationId = "" } = useParams();
  const registration = useRegistration(registrationId);
  return (
    <>
      <p>
        <Link to="/panel/clientes/registros">← Registros de clientes</Link>
      </p>
      {registration.isPending && <p>Cargando…</p>}
      {registration.isError && <ProblemAlert problem={problemOf(registration.error)} />}
      {registration.data && <Review review={registration.data.review} etag={registration.data.etag} />}
    </>
  );
}

function Review({ review, etag }: { review: RegistrationReview; etag: string }) {
  const { session } = useSession();
  const names = useCoverageNames();
  const me = session.status === "authenticated" ? session.me : null;
  const reviewer = me ? hasAnyRole(me, ["sales_advisor", "admin"]) : false;
  const credit = me ? hasAnyRole(me, ["billing", "admin"]) : false;

  const [choices, setChoices] = useState<Record<number, string>>(() =>
    Object.fromEntries(review.branchReviews.map((branch) => [branch.branchId, branch.suggestedCustomerId ?? ""])),
  );
  const [codes, setCodes] = useState<Record<number, string>>({});
  const [rejecting, setRejecting] = useState(false);
  const { act, busy, feedback } = useReviewAction("Alguien revisó este registro mientras lo veías. Ya lo recargué: míralo otra vez.");

  const erpCustomers = review.erpCustomers ?? [];
  const isNew = review.status === "new_customer";
  const canApprove = (review.status === "pending" && reviewer) || (isNew && credit);
  const canSendToCredit = review.status === "pending" && reviewer;
  const canReject = review.status === "pending" || review.status === "new_customer" || review.status === "approved";
  const ready = review.branchReviews.every((branch) => {
    const choice = choices[branch.branchId];
    return choice === NEW ? Boolean(codes[branch.branchId]?.trim()) : Boolean(choice);
  });

  const approve = () =>
    act(
      () =>
        api.customers.POST("/business-registrations/{registrationId}/approve", {
          params: { path: { registrationId: review.registrationId }, header: { "If-Match": etag } },
          body: {
            branches: review.branchReviews.map((branch) =>
              choices[branch.branchId] === NEW
                ? { branchId: branch.branchId, erpCode: codes[branch.branchId].trim() }
                : { branchId: branch.branchId, customerId: choices[branch.branchId] },
            ),
          },
        }),
      "Aprobado. Al cliente le llegó el aviso y ya puede comprar.",
    );

  const sendToCredit = () =>
    act(
      () =>
        api.customers.POST("/business-registrations/{registrationId}/send-to-credit", {
          params: { path: { registrationId: review.registrationId }, header: { "If-Match": etag } },
        }),
      "Lo pasamos a cartera para crearlo en el ERP.",
    );

  const reject = async (note: string) => {
    const done = await act(
      () =>
        api.customers.POST("/business-registrations/{registrationId}/reject", {
          params: { path: { registrationId: review.registrationId }, header: { "If-Match": etag } },
          body: { note },
        }),
      review.status === "approved" ? "Retiramos la aprobación. Al cliente le llegó el motivo." : "Rechazado. Al cliente le llegó el motivo.",
    );
    if (done) setRejecting(false);
  };

  const municipality = (id: number) => names.data?.municipalities.get(id) ?? `Municipio ${id}`;

  return (
    <>
      <div className={styles.status}>
        <h1>{review.businessName}</h1>
        {statusBadge(review.status)}
        {review.quickReviewRequested && <span className={`${panelStyles.badge} ${panelStyles.warn}`}>Verificación rápida</span>}
      </div>
      <p className={styles.lead}>Enviado el {formatDate(review.createdAt)}</p>

      {review.documentHasApprovedAccount && (
        <Alert tone="error" title="Este documento ya tiene otra cuenta aprobada">
          Una sola cuenta por documento: rechaza este registro con el motivo.
        </Alert>
      )}
      {feedback}
      {review.status === "approved" && <OpenChanges registrationId={review.registrationId} />}

      <section className={styles.panel} aria-labelledby="registration-data">
        <h2 id="registration-data">Lo que escribió el cliente</h2>
        <dl className={styles.facts}>
          <dt>Documento</dt>
          <dd>
            {review.documentType} {review.taxId}
          </dd>
          <dt>Razón social</dt>
          <dd>{review.legalName}</dd>
          <dt>Teléfono</dt>
          <dd>{review.phone}</dd>
          <dt>Correo</dt>
          <dd>{review.email}</dd>
        </dl>
        <p className={panelStyles.muted}>
          {erpCustomers.length === 0
            ? "No hay clientes del ERP con este documento. Si el negocio es nuevo, pásalo a cartera."
            : erpCustomers.length === 1
              ? "Hay 1 cliente del ERP con este documento."
              : `Hay ${erpCustomers.length} clientes del ERP con este documento.`}
        </p>
      </section>

      {review.branchReviews.map((branch, index) => {
        const choice = choices[branch.branchId] ?? "";
        const chosen = erpCustomers.find((customer) => customer.customerId === choice);
        return (
          <section key={branch.branchId} className={styles.panel} aria-labelledby={`branch-${branch.branchId}`}>
            <h2 id={`branch-${branch.branchId}`}>Sucursal {index + 1}</h2>
            <div className={styles.compare}>
              <div>
                <h3>Registro</h3>
                <dl className={styles.facts}>
                  <dt>Dirección</dt>
                  <dd>
                    {branch.branch.address}
                    {branch.branch.neighborhood ? `, ${branch.branch.neighborhood}` : ""}
                  </dd>
                  <dt>Municipio</dt>
                  <dd>{municipality(branch.branch.municipalityId)}</dd>
                  <dt>Ubicación</dt>
                  <dd>{branch.branch.latitude != null ? `${branch.branch.latitude}, ${branch.branch.longitude}` : "Sin GPS"}</dd>
                </dl>
              </div>
              <div>
                <h3>En el ERP</h3>
                {chosen ? <ErpFacts customer={chosen} municipality={municipality} /> : <p className={panelStyles.muted}>Sin escoger.</p>}
                {chosen && choice === branch.suggestedCustomerId && <p className={styles.changed}>{describeChanges(branch.changedFields)}</p>}
              </div>
            </div>
            {canApprove && (
              <>
                <SelectField
                  label={`Cliente del ERP de la sucursal ${index + 1}`}
                  value={choice}
                  onChange={(event) => setChoices((current) => ({ ...current, [branch.branchId]: event.target.value }))}
                >
                  <option value="">Escoge el cliente</option>
                  <ErpCustomerOptions customers={erpCustomers} />
                  {isNew && <option value={NEW}>Cliente nuevo: escribir el código del ERP</option>}
                </SelectField>
                {choice === NEW && (
                  <TextField
                    label={`Código del ERP de la sucursal ${index + 1}`}
                    hint="El código que le diste al crearlo en el ERP."
                    maxLength={30}
                    value={codes[branch.branchId] ?? ""}
                    onChange={(event) => setCodes((current) => ({ ...current, [branch.branchId]: event.target.value }))}
                  />
                )}
              </>
            )}
          </section>
        );
      })}

      <div className={styles.actions}>
        {canApprove && (
          <Button onClick={approve} disabled={busy || !ready || review.documentHasApprovedAccount}>
            Aprobar
          </Button>
        )}
        {canSendToCredit && (
          <Button variant="secondary" onClick={sendToCredit} disabled={busy}>
            Pasar a cartera (cliente nuevo)
          </Button>
        )}
        {canReject && !rejecting && (
          <Button variant="ghost" onClick={() => setRejecting(true)} disabled={busy}>
            {review.status === "approved" ? "Retirar la aprobación" : "Rechazar"}
          </Button>
        )}
      </div>
      {isNew && !credit && <p className={panelStyles.muted}>Está en cartera: lo aprueba cartera cuando lo cree en el ERP.</p>}

      {rejecting && (
        <RejectPanel
          title={review.status === "approved" ? "Retirar la aprobación" : "Rechazar el registro"}
          action={review.status === "approved" ? "Retirar" : "Rechazar"}
          busy={busy}
          onReject={reject}
          onClose={() => setRejecting(false)}
        />
      )}
    </>
  );
}

/** Los cambios que pidió después de aprobado. La lista no filtra por registro: se buscan entre los abiertos. */
function OpenChanges({ registrationId }: { registrationId: string }) {
  const changes = useBusinessChangeList("", 0, 100);
  if (!changes.data) return null;
  const { items, page } = changes.data;
  const own = items.filter((change) => change.registrationId === registrationId);
  const more = page.totalElements > items.length;
  if (own.length === 0 && !more) return null;
  return (
    <section className={styles.panel} aria-labelledby="open-changes">
      <h2 id="open-changes">Cambios por revisar</h2>
      <ul>
        {own.map((change) => (
          <li key={change.changeId}>
            <Link to={`/panel/clientes/registros/cambios/${change.changeId}`}>
              {CHANGE_TYPE_LABEL[change.changeType]} · {formatDate(change.createdAt)}
            </Link>
          </li>
        ))}
        {more && (
          <li>
            <Link to="/panel/clientes/registros/cambios">Ver todos los cambios por revisar</Link>
          </li>
        )}
      </ul>
    </section>
  );
}
