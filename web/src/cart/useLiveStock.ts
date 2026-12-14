import { useEffect, useRef } from "react";

import { live } from "../notifications/liveTopics";

interface StockChanged {
  agencyId: number;
  presentationId: string;
  availableBoxes: number;
}

/**
 * Avisa cuando cambian las cajas de una presentación en esa agencia (07-api/realtime.md, stock_changed). Sin agencia no
 * escucha: nadie ve cajas sin escoger su sucursal.
 */
export function useLiveStock(agencyId: number | undefined, presentationId: string, onBoxes: (availableBoxes: number) => void): void {
  const latest = useRef(onBoxes);
  useEffect(() => {
    latest.current = onBoxes;
  });
  useEffect(() => {
    if (agencyId === undefined) return;
    return live.listen<StockChanged>(`/topic/catalog/agencies/${agencyId}/presentations/${presentationId}/stock`, ({ availableBoxes }) =>
      latest.current(availableBoxes),
    );
  }, [agencyId, presentationId]);
}
