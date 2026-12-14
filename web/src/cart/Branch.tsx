import { useState } from "react";

import { Dialog, dialogActions } from "../components/Dialog";
import { Alert, Button, ProblemAlert } from "../components/ui";
import { problemOf } from "../api/api";
import { useCoverageNames, useMyRegistration } from "../customers/queries";
import styles from "./Cart.module.css";
import { useCart } from "./CartProvider";
import { accessOf } from "./queries";

/** Para cuál sucursal es el pedido, con "Cambiar" si puede ser otra (C1). Solo la ve un cliente que puede pedir. */
export function BranchLine() {
  const { state } = useCart();
  if (!state) return null;
  return <CustomerBranchLine />;
}

function CustomerBranchLine() {
  const { state, askBranch } = useCart();
  const registration = useMyRegistration();
  const { branches } = accessOf(registration.data ?? null);
  const chosen = state?.cart.branch;
  const others = branches.filter((branch) => branch.customerId !== chosen?.customerId);
  if (!chosen) {
    if (branches.length < 2) return null;
    return (
      <p className={styles.branchLine}>
        <Button variant="secondary" onClick={askBranch}>
          Escoge tu sucursal para ver cuántas cajas hay
        </Button>
      </p>
    );
  }
  return (
    <p className={styles.branchLine}>
      <span>
        Para: {chosen.address} · {chosen.municipalityName.split(",")[0]}
      </span>
      {others.length > 0 && (
        <Button variant="ghost" className={styles.flush} onClick={askBranch} aria-label="Cambiar de sucursal">
          Cambiar
        </Button>
      )}
    </p>
  );
}

/** Escoger la sucursal. Si la nueva es de otra agencia y ya lleva productos, avisa antes de cambiar. */
export function BranchDialog({ onClose }: { onClose: () => void }) {
  const { state, chooseBranch } = useCart();
  const registration = useMyRegistration();
  const names = useCoverageNames();
  const { branches } = accessOf(registration.data ?? null);
  const current = state?.cart.branch;
  const [picked, setPicked] = useState(current?.customerId);
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);
  // Un municipio sin cobertura no trae nombre: va solo la dirección
  const municipality = (id: number) => {
    const name = names.data?.municipalities.get(id)?.split(",")[0];
    return name ? ` · ${name}` : "";
  };
  const choice = branches.find((branch) => branch.customerId === picked);
  const moves = Boolean(choice && current && state.cart.items.length > 0 && choice.agencyId !== current.agencyId);

  const save = async () => {
    if (!choice?.customerId) return;
    if (choice.customerId === current?.customerId) return onClose();
    setSaving(true);
    setFailed(null);
    setFailed(await chooseBranch(choice.customerId));
    setSaving(false);
  };

  return (
    <Dialog title="¿Para cuál sucursal es?" onClose={onClose}>
      {failed && <Alert tone="error">{failed}</Alert>}
      {registration.isError && <ProblemAlert problem={problemOf(registration.error)} />}
      <div role="radiogroup" aria-label="Sucursales" className={styles.branchOptions}>
        {branches.map((branch) => (
          <label key={branch.branchId} className={styles.branchOption}>
            <input type="radio" name="cart-branch" checked={branch.customerId === picked} onChange={() => setPicked(branch.customerId ?? undefined)} />
            <span>
              {branch.address}
              {branch.neighborhood ? `, ${branch.neighborhood}` : ""}
              {municipality(branch.municipalityId)}
            </span>
          </label>
        ))}
      </div>
      <div aria-live="polite">
        {moves && <p className={styles.branchWarning}>Esta sucursal la atiende otra agencia. Vamos a revisar cuántas cajas hay allá.</p>}
      </div>
      <div className={dialogActions}>
        <Button onClick={save} disabled={!choice || saving}>
          {saving ? "Revisando…" : "Usar esta sucursal"}
        </Button>
        <Button variant="ghost" onClick={onClose}>
          Cancelar
        </Button>
      </div>
    </Dialog>
  );
}
