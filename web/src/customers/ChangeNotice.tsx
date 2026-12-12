import { useState } from "react";

import { Button } from "../components/ui";
import styles from "./Business.module.css";
import { useBusinessChanges, type MyChange } from "./businessChanges";

/**
 * Un cambio en revisión: qué pidió y cómo cancelarlo. Nunca dice si pasó a cartera (HU-CUS-005 CA3).
 *
 * @param onCancelled ya no está en revisión; recibe lo que hay que decirle al cliente
 */
export function ChangeInReview({
  change,
  summary,
  explanation = "Tu cambio está en revisión. Mientras tanto, seguimos usando los datos anteriores.",
  cancelLabel = "Cancelar cambio",
  onCancelled,
}: {
  change: MyChange;
  summary?: string;
  explanation?: string;
  cancelLabel?: string;
  onCancelled: (message: string) => void;
}) {
  const { cancel } = useBusinessChanges();
  const [cancelling, setCancelling] = useState(false);
  const [failure, setFailure] = useState("");
  return (
    <div className={styles.change} tabIndex={-1} data-return-focus="notice">
      {summary && <strong>En revisión: {summary}</strong>}
      <p>{explanation}</p>
      <Button
        variant="secondary"
        disabled={cancelling}
        onClick={async () => {
          setCancelling(true);
          setFailure("");
          const { closed, message } = await cancel(change.changeId);
          setCancelling(false);
          if (closed) onCancelled(message);
          else setFailure(message);
        }}
      >
        {cancelling ? "Cancelando…" : cancelLabel}
      </Button>
      {failure && (
        <p role="alert" className={styles.fieldError}>
          {failure}
        </p>
      )}
    </div>
  );
}

/** El motivo del último rechazo, hasta que pida otro cambio. */
export function ChangeRejected({ change, title }: { change: MyChange; title: string }) {
  return (
    <div className={`${styles.change} ${styles.rejected}`}>
      <strong>{title}</strong>
      <p>Motivo: {change.reviewNote}</p>
    </div>
  );
}
