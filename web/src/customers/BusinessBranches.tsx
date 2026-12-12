import { useId, useState } from "react";

import { Button } from "../components/ui";
import { panelStyles } from "../panel/PanelLayout";
import { BranchForm } from "./BranchForm";
import styles from "./Business.module.css";
import { describeBranchChange, useReturnFocus, type MyChange } from "./businessChanges";
import { ChangeInReview, ChangeRejected } from "./ChangeNotice";
import { useCoverageNames, type MyRegistration } from "./queries";

type Branch = MyRegistration["branches"][number];
type MunicipalityName = (id: number) => string;

/**
 * HU-CUS-005 CA1 y CA3: las sucursales, la primera abierta y las demás cerradas, y las que pidió agregar. Las
 * deshabilitadas y las que no se aprobaron van al final.
 */
export function BusinessBranches({ registration }: { registration: MyRegistration }) {
  const names = useCoverageNames();
  const [adding, setAdding] = useState(false);
  const [message, setMessage] = useState("");
  const { container, returnFocus } = useReturnFocus<HTMLDivElement>();
  const approved = registration.status === "approved";
  const municipality: MunicipalityName = (id) => names.data?.municipalities.get(id) ?? `Municipio ${id}`;
  const branches = [...registration.branches].sort((a, b) => Number(a.disabled ?? false) - Number(b.disabled ?? false));
  const changes = registration.changes ?? [];

  return (
    <section className={styles.panel} aria-labelledby="business-branches">
      <div className={styles.sectionHead} ref={container}>
        <h2 id="business-branches">Sucursales ({branches.length})</h2>
        {approved && !adding && (
          <Button
            variant="secondary"
            data-return-focus="button"
            onClick={() => {
              setMessage("");
              setAdding(true);
            }}
          >
            Agregar sucursal
          </Button>
        )}
      </div>
      {adding && (
        <BranchForm
          onClose={(sent) => {
            returnFocus("button");
            setMessage(sent ? "Enviamos tu sucursal a revisión." : "");
            setAdding(false);
          }}
        />
      )}
      {/* Siempre está en la página: así el lector de pantalla anuncia el mensaje cuando llega */}
      <p role="status" className={styles.saved}>
        {message}
      </p>
      <ul className={styles.branches}>
        {branches.map((branch, index) => (
          <BranchItem
            key={branch.branchId}
            branch={branch}
            change={changes.find((change) => change.changeType === "branch_update" && change.branchId === branch.branchId)}
            municipality={municipality}
            approved={approved}
            startsOpen={index === 0}
          />
        ))}
        {changes
          .filter((change) => change.changeType === "new_branch")
          .map((change) => (
            <RequestedBranch
              key={change.changeId}
              change={change}
              municipality={municipality}
              onCancelled={(text) => {
                returnFocus("button");
                setMessage(text);
              }}
            />
          ))}
      </ul>
      {approved && <p className={panelStyles.muted}>¿Cerraste una sucursal? Escríbele a tu asesor.</p>}
    </section>
  );
}

function branchTitle(branch: { address: string; neighborhood?: string | null; municipalityId: number }, municipality: MunicipalityName) {
  return `${branch.address}${branch.neighborhood ? `, ${branch.neighborhood}` : ""} · ${municipality(branch.municipalityId).split(",")[0]}`;
}

function badge(text: string, tone = panelStyles.neutral) {
  return <span className={`${panelStyles.badge} ${tone}`}>{text}</span>;
}

function BranchItem({
  branch,
  change,
  municipality,
  approved,
  startsOpen,
}: {
  branch: Branch;
  change?: MyChange;
  municipality: MunicipalityName;
  approved: boolean;
  startsOpen: boolean;
}) {
  const [open, setOpen] = useState(startsOpen);
  const [editing, setEditing] = useState(false);
  const [message, setMessage] = useState("");
  const { container, returnFocus } = useReturnFocus<HTMLDivElement>();
  const detailId = useId();
  const inReview = change?.status === "in_review";
  return (
    <li className={branch.disabled ? panelStyles.muted : undefined}>
      <button
        type="button"
        className={styles.branchButton}
        aria-expanded={open}
        aria-controls={open ? detailId : undefined}
        onClick={() => setOpen(!open)}
      >
        <span className={styles.branchSign} aria-hidden="true">
          {open ? "−" : "+"}
        </span>
        <span className={styles.branchName}>{branchTitle(branch, municipality)}</span>
        {branch.disabled && badge("Deshabilitada")}
        {inReview && badge("En revisión")}
      </button>
      {branch.disabled && <p className={styles.branchNote}>Motivo: {branch.disabledReason}</p>}
      {approved && !branch.canReserve && !branch.disabled && (
        <p className={styles.branchNote}>Por ahora no puede reservar; pregúntale a tu asesor.</p>
      )}
      {change?.status === "rejected" && !branch.disabled && !editing && (
        <div className={styles.branchNote}>
          <ChangeRejected change={change} title="No aplicamos el cambio que pediste" />
        </div>
      )}
      {/* Cerrada se oculta sin desmontarse: lo que estaba escribiendo sigue ahí al volver a abrirla */}
      <div id={detailId} ref={container} className={styles.branchNote} hidden={!open}>
        {editing ? (
          <BranchForm
            current={branch}
            municipality={municipality(branch.municipalityId)}
            onClose={(sent) => {
              returnFocus(sent ? "notice" : "button");
              setMessage(sent ? "Enviamos tu cambio a revisión." : "");
              setEditing(false);
            }}
          />
        ) : (
          open && (
            <>
              <dl className={styles.facts}>
                <dt>Dirección</dt>
                <dd>{branch.address}</dd>
                <dt>Barrio</dt>
                <dd>{branch.neighborhood || "Sin barrio"}</dd>
                <dt>Municipio</dt>
                <dd>{municipality(branch.municipalityId)}</dd>
                <dt>Ubicación</dt>
                <dd>{branch.latitude == null ? "Sin guardar" : "Guardada"}</dd>
              </dl>
              {inReview && change.branch && (
                <ChangeInReview
                  change={change}
                  summary={describeBranchChange(branch, change.branch, municipality)}
                  onCancelled={(text) => {
                    returnFocus("button");
                    setMessage(text);
                  }}
                />
              )}
              {approved && !branch.disabled && !inReview && (
                <Button
                  variant="secondary"
                  data-return-focus="button"
                  aria-label={`Editar la sucursal ${branch.address}`}
                  onClick={() => {
                    setMessage("");
                    setEditing(true);
                  }}
                >
                  Editar
                </Button>
              )}
            </>
          )
        )}
        <p role="status" className={styles.saved}>
          {message}
        </p>
      </div>
    </li>
  );
}

/** Una sucursal que pidió agregar: todavía no puede pedir desde ella. */
function RequestedBranch({
  change,
  municipality,
  onCancelled,
}: {
  change: MyChange;
  municipality: MunicipalityName;
  onCancelled: (message: string) => void;
}) {
  if (!change.branch) return null;
  const rejected = change.status === "rejected";
  return (
    <li>
      <div className={styles.requestedHead}>
        <span className={styles.branchName}>{branchTitle(change.branch, municipality)}</span>
        {rejected ? badge("No aprobada", panelStyles.warn) : badge("En revisión")}
      </div>
      <div className={styles.branchNote}>
        {rejected ? (
          <ChangeRejected change={change} title="No agregamos esta sucursal" />
        ) : (
          <ChangeInReview
            change={change}
            explanation="Tu sucursal está en revisión. Te avisamos cuando puedas pedir desde ella."
            cancelLabel="Cancelar solicitud"
            onCancelled={onCancelled}
          />
        )}
      </div>
    </li>
  );
}
