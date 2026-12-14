import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { api, problemOf } from "../api/api";
import { Alert, Button, ProblemAlert } from "../components/ui";
import { panelStyles } from "../panel/PanelLayout";
import styles from "./Business.module.css";
import { customerKeys, type MyRegistration } from "./queries";

/** Pedir que revisen el registro de primero (HU-CUS-002 CA3). Lo usan Mi negocio y el aviso al agregar al carrito. */
export function QuickReview({ registration }: { registration: MyRegistration }) {
  const queryClient = useQueryClient();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [asking, setAsking] = useState(false);

  const ask = async () => {
    setProblem(null);
    setAsking(true);
    const { error, response } = await api.customers.POST("/me/business-registration/quick-review");
    setAsking(false);
    if (!response.ok) {
      setProblem(problemOf(error));
      return;
    }
    await queryClient.invalidateQueries({ queryKey: customerKeys.mine });
  };

  if (registration.quickReviewRequested) {
    return <Alert tone="info">Pediste la verificación rápida: tu solicitud pasó de primera en la lista.</Alert>;
  }
  return (
    <>
      <div className={styles.actions}>
        <Button onClick={ask} disabled={asking}>
          {asking ? "Pidiendo…" : "Pedir verificación rápida"}
        </Button>
        <span className={panelStyles.muted}>Úsala si necesitas comprar ya: tu solicitud pasa de primera.</span>
      </div>
      <ProblemAlert problem={problem} />
    </>
  );
}
