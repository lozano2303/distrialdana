import type { CustomersSchemas } from "@distrialdana/api-client";
import { useState } from "react";
import { Link, useParams } from "react-router";

import { formatDate } from "../../account/queries";
import { api, problemOf } from "../../api/api";
import { Alert, Button, checkClass, ProblemAlert, SelectField, TextField } from "../../components/ui";
import styles from "../../customers/Business.module.css";
import { useCoverageNames } from "../../customers/queries";
import { useSession } from "../../session/SessionProvider";
import { canSeeCustomers, hasAnyRole } from "../access";
import { panelStyles } from "../PanelLayout";
import { changeBadge } from "./changeBadge";
import { CHANGE_TYPE_LABEL, useBusinessChange, type ChangeReview } from "./changeQueries";
import { ErpCustomerOptions, ErpFacts, RejectPanel, useReviewAction } from "./reviewParts";

type Branch = CustomersSchemas["BranchInput"];
type MunicipalityName = (id: number) => string;

const NEW = "__new__";

/**
 * HU-CUS-005 CA4, CA6 y CA7: lo que pide el cliente al lado de lo de hoy. Quien aprueba decide si va también al ERP;
 * una sucursal nueva se une a un cliente del ERP o pasa a cartera.
 */
export function BusinessChangeReviewPage() {
  const { changeId = "" } = useParams();
  const change = useBusinessChange(changeId);
  return (
    <>
      <p>
        <Link to="/panel/clientes/registros/cambios">← Cambios</Link>
      </p>
      {change.isPending && <p>Cargando…</p>}
      {change.isError && <ProblemAlert problem={problemOf(change.error)} />}
      {change.data && <Review key={changeId} change={change.data.review} etag={change.data.etag} />}
    </>
  );
}

function Review({ change, etag }: { change: ChangeReview; etag: string }) {
  const { session } = useSession();
  const names = useCoverageNames();
  const { act, busy, feedback } = useReviewAction("Este cambio se movió mientras lo veías. Ya lo recargué: míralo otra vez.");
  const [syncErp, setSyncErp] = useState(true);
  const [choice, setChoice] = useState(change.suggestedCustomerId ?? "");
  const [erpCode, setErpCode] = useState("");
  const [rejecting, setRejecting] = useState(false);

  const me = session.status === "authenticated" ? session.me : null;
  const inCredit = change.status === "new_customer";
  const open = change.status === "pending" || inCredit;
  const canReview = open && me !== null && hasAnyRole(me, inCredit ? ["billing", "admin"] : ["sales_advisor", "admin"]);
  const isNewBranch = change.changeType === "new_branch";
  const toErp = change.erpSyncRequired || syncErp;
  const erpCustomers = change.erpCustomers ?? [];
  // Cartera sin clientes para escoger va directo al código
  const link = inCredit && erpCustomers.length === 0 ? NEW : choice;
  const ready = !isNewBranch || (link === NEW ? erpCode.trim() !== "" : link !== "");
  const municipality: MunicipalityName = (id) => names.data?.municipalities.get(id) ?? `Municipio ${id}`;

  const params = { path: { changeId: change.changeId }, header: { "If-Match": etag } };

  const approve = () =>
    act(
      () =>
        api.customers.POST("/business-changes/{changeId}/approve", {
          params,
          body: !isNewBranch ? { syncErp: toErp } : link === NEW ? { erpCode: erpCode.trim() } : { customerId: link },
        }),
      isNewBranch
        ? "Aprobada. Al cliente le llegó el aviso y ya puede pedir desde esa sucursal."
        : toErp
          ? "Aprobado. El cambio quedó en la lista para el ERP y al cliente le llegó el aviso."
          : "Aprobado solo en la plataforma. Al cliente le llegó el aviso.",
    );

  const sendToCredit = () =>
    act(() => api.customers.POST("/business-changes/{changeId}/send-to-credit", { params }), "La pasamos a cartera para crearla en el ERP.");

  const reject = async (note: string) => {
    const done = await act(
      () => api.customers.POST("/business-changes/{changeId}/reject", { params, body: { note } }),
      "Rechazado. Al cliente le llegó el motivo.",
    );
    if (done) setRejecting(false);
  };

  return (
    <>
      <div className={styles.status}>
        <h1>{change.businessName}</h1>
        {changeBadge(change.status)}
      </div>
      <p className={styles.lead}>
        {change.currentBranch ? `Sucursal ${change.currentBranch.address}` : CHANGE_TYPE_LABEL[change.changeType]} · Enviado el{" "}
        {formatDate(change.createdAt)}
      </p>
      <p className={styles.actions}>
        <Link to={`/panel/clientes/registros/${change.registrationId}`}>Ver registro</Link>
        {change.customerId && me && canSeeCustomers(me) && <Link to={`/panel/clientes/${change.customerId}`}>Ver cliente</Link>}
      </p>
      {feedback}

      <section className={styles.panel} aria-labelledby="change-request">
        <h2 id="change-request">{isNewBranch ? "Sucursal que quiere agregar" : "Cambio"}</h2>
        {isNewBranch && change.branch ? (
          <div className={styles.compare}>
            <div>
              <h3>Solicitud</h3>
              <BranchFacts branch={change.branch} municipality={municipality} />
            </div>
            {open && (
              <div>
                <h3>En el ERP</h3>
                <ChosenCustomer customer={erpCustomers.find((customer) => customer.customerId === link)} municipality={municipality} />
              </div>
            )}
          </div>
        ) : (
          <ChangeTable change={change} open={open} municipality={municipality} />
        )}

        {open && isNewBranch && (
          <p className={panelStyles.muted}>
            {erpCustomers.length === 0
              ? `No hay clientes del ERP sin cuenta con este documento.${inCredit ? "" : " Si la sucursal es nueva, la crea cartera."}`
              : erpCustomers.length === 1
                ? "Hay 1 cliente del ERP sin cuenta con este documento."
                : `Hay ${erpCustomers.length} clientes del ERP sin cuenta con este documento.`}
          </p>
        )}
        {canReview && isNewBranch && erpCustomers.length > 0 && (
          <SelectField label="Cliente del ERP" value={choice} onChange={(event) => setChoice(event.target.value)}>
            <option value="">Escoge el cliente</option>
            <ErpCustomerOptions customers={erpCustomers} />
            {inCredit && <option value={NEW}>Cliente nuevo: escribir el código del ERP</option>}
          </SelectField>
        )}
        {canReview && isNewBranch && link === NEW && (
          <TextField
            label="Código del ERP"
            hint="El código que le diste al crearla en el ERP."
            maxLength={30}
            value={erpCode}
            onChange={(event) => setErpCode(event.target.value)}
          />
        )}

        {canReview && change.agencyChanges && (
          <Alert tone="info" title="El municipio nuevo es de otra agencia">
            El cliente sigue con la agencia de hoy hasta que el ERP la cambie y llegue en la importación.
          </Alert>
        )}
        {canReview && !isNewBranch && (
          <>
            <label className={checkClass}>
              <input
                type="checkbox"
                checked={toErp}
                disabled={change.erpSyncRequired}
                aria-describedby="sync-erp-hint"
                onChange={(event) => setSyncErp(event.target.checked)}
              />
              Actualizar también en el ERP
            </label>
            <p id="sync-erp-hint" className={panelStyles.muted}>
              {change.erpSyncRequired
                ? "Cambia el municipio, y de ahí sale la agencia: siempre va al ERP."
                : toErp
                  ? "Pasa a la lista de cambios que carga cartera."
                  : "El cambio queda solo en la plataforma, y la importación no lo vuelve a poner en la lista."}
            </p>
          </>
        )}
      </section>

      {canReview && (
        <div className={styles.actions}>
          <Button onClick={approve} disabled={busy || !ready}>
            Aprobar
          </Button>
          {isNewBranch && !inCredit && (
            <Button variant="secondary" onClick={sendToCredit} disabled={busy}>
              Pasar a cartera
            </Button>
          )}
          {!rejecting && (
            <Button variant="ghost" onClick={() => setRejecting(true)} disabled={busy}>
              Rechazar
            </Button>
          )}
        </div>
      )}
      {inCredit && !canReview && <p className={panelStyles.muted}>Está en cartera: la aprueba cartera cuando la cree en el ERP.</p>}
      {canReview && rejecting && (
        <RejectPanel title="Rechazar el cambio" action="Rechazar" busy={busy} onReject={reject} onClose={() => setRejecting(false)} />
      )}
    </>
  );
}

type Row = { label: string; today: string; requested: string };

/** Solo lo que cambia. Ya cerrado, lo de hoy puede ser otra cosa: entonces se muestra nada más lo que pidió. */
function ChangeTable({ change, open, municipality }: { change: ChangeReview; open: boolean; municipality: MunicipalityName }) {
  const rows = open ? changedRows(change, municipality) : requestedRows(change, municipality);
  return (
    <div className={`${panelStyles.tableWrap} ${styles.changeTable}`}>
      <table className={panelStyles.table}>
        <thead>
          <tr>
            <th scope="col">Dato</th>
            {open && <th scope="col">Hoy en la plataforma</th>}
            <th scope="col">{open ? "Lo que pide" : "Lo que pidió"}</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row.label}>
              <th scope="row">{row.label}</th>
              {open && <td>{row.today}</td>}
              <td className={open ? styles.changed : undefined}>{row.requested}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function changedRows(change: ChangeReview, municipality: MunicipalityName): Row[] {
  const changed = new Set(change.changedFields.map((field) => (field === "latitude" || field === "longitude" ? "location" : field)));
  return allRows(change, municipality)
    .filter(([field]) => changed.has(field))
    .map(([, row]) => row);
}

const requestedRows = (change: ChangeReview, municipality: MunicipalityName) => allRows(change, municipality).map(([, row]) => row);

function allRows({ mainInfo, currentMainInfo, branch, currentBranch }: ChangeReview, municipality: MunicipalityName): [string, Row][] {
  if (mainInfo) {
    return [
      ["legalName", { label: "Razón social", today: currentMainInfo?.legalName ?? "—", requested: mainInfo.legalName }],
      ["businessName", { label: "Nombre", today: currentMainInfo?.businessName ?? "—", requested: mainInfo.businessName }],
    ];
  }
  const today = branchValues(currentBranch, municipality);
  const requested = branchValues(branch, municipality);
  return (Object.keys(BRANCH_LABEL) as BranchField[]).map((field) => [
    field,
    { label: BRANCH_LABEL[field], today: today[field], requested: requested[field] },
  ]);
}

const BRANCH_LABEL = { address: "Dirección", neighborhood: "Barrio", municipalityId: "Municipio", location: "Ubicación" };
type BranchField = keyof typeof BRANCH_LABEL;

function branchValues(branch: Branch | undefined, municipality: MunicipalityName): Record<BranchField, string> {
  if (!branch) return { address: "—", neighborhood: "—", municipalityId: "—", location: "—" };
  return {
    address: branch.address,
    neighborhood: branch.neighborhood || "Sin barrio",
    municipalityId: municipality(branch.municipalityId),
    location: branch.latitude != null ? `${branch.latitude}, ${branch.longitude}` : "Sin GPS",
  };
}

function BranchFacts({ branch, municipality }: { branch: Branch; municipality: MunicipalityName }) {
  const values = branchValues(branch, municipality);
  return (
    <dl className={styles.facts}>
      {(Object.keys(BRANCH_LABEL) as BranchField[]).map((field) => (
        <div key={field} className={styles.fact}>
          <dt>{BRANCH_LABEL[field]}</dt>
          <dd>{values[field]}</dd>
        </div>
      ))}
    </dl>
  );
}

function ChosenCustomer({ customer, municipality }: { customer?: Parameters<typeof ErpFacts>[0]["customer"]; municipality: MunicipalityName }) {
  return customer ? <ErpFacts customer={customer} municipality={municipality} /> : <p className={panelStyles.muted}>Sin escoger.</p>;
}
