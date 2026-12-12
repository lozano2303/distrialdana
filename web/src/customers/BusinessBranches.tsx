import { useId, useState } from "react";

import { panelStyles } from "../panel/PanelLayout";
import styles from "./Business.module.css";
import { useCoverageNames, type MyRegistration } from "./queries";

type Branch = MyRegistration["branches"][number];

/** HU-CUS-005 CA1: las sucursales, la primera abierta y las demás cerradas. Las deshabilitadas van al final. */
export function BusinessBranches({ registration }: { registration: MyRegistration }) {
  const names = useCoverageNames();
  const approved = registration.status === "approved";
  const branches = [...registration.branches].sort((a, b) => Number(a.disabled ?? false) - Number(b.disabled ?? false));
  return (
    <section className={styles.panel} aria-labelledby="business-branches">
      <h2 id="business-branches">Sucursales ({branches.length})</h2>
      <ul className={styles.branches}>
        {branches.map((branch, index) => (
          <BranchItem
            key={branch.branchId}
            branch={branch}
            municipality={names.data?.municipalities.get(branch.municipalityId) ?? `Municipio ${branch.municipalityId}`}
            approved={approved}
            startsOpen={index === 0}
          />
        ))}
      </ul>
      {approved && <p className={panelStyles.muted}>¿Cerraste una sucursal? Escríbele a tu asesor.</p>}
    </section>
  );
}

function BranchItem({ branch, municipality, approved, startsOpen }: { branch: Branch; municipality: string; approved: boolean; startsOpen: boolean }) {
  const [open, setOpen] = useState(startsOpen);
  const detailId = useId();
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
        <span className={styles.branchName}>
          {branch.address}
          {branch.neighborhood ? `, ${branch.neighborhood}` : ""} · {municipality.split(",")[0]}
        </span>
        {branch.disabled && <span className={`${panelStyles.badge} ${panelStyles.neutral}`}>Deshabilitada</span>}
      </button>
      {branch.disabled && <p className={styles.branchNote}>Motivo: {branch.disabledReason}</p>}
      {approved && !branch.canReserve && !branch.disabled && (
        <p className={styles.branchNote}>Por ahora no puede reservar; pregúntale a tu asesor.</p>
      )}
      {open && (
        <dl id={detailId} className={`${styles.facts} ${styles.branchFacts}`}>
          <dt>Dirección</dt>
          <dd>{branch.address}</dd>
          <dt>Barrio</dt>
          <dd>{branch.neighborhood || "Sin barrio"}</dd>
          <dt>Municipio</dt>
          <dd>{municipality}</dd>
          <dt>Ubicación</dt>
          <dd>{branch.latitude == null ? "Sin guardar" : "Guardada"}</dd>
        </dl>
      )}
    </li>
  );
}
