import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";

import { live } from "../notifications/liveTopics";

const CHAT = new Set(["quote_message_created", "quote_messages_read"]);

/**
 * Vuelve a pedir la cotización cuando cambia en otro lado: la tomaron, tiene precios o la cancelaron (07-api/realtime.md,
 * quote_status_changed). Solo trae la versión; se pide toda otra vez. Al volver de una caída también. Lo del chat, que
 * llega por el mismo destino, lo atiende el chat.
 *
 * @param queryKeys lo que hay que volver a pedir
 * @param enabled solo quien puede mirarla: el servidor niega a los demás
 */
export function useLiveQuote(quoteId: string, queryKeys: readonly (readonly unknown[])[], enabled: boolean): void {
  const queryClient = useQueryClient();
  const keys = JSON.stringify(queryKeys);
  useEffect(() => {
    if (!enabled || !quoteId) return;
    const refresh = () => {
      for (const queryKey of JSON.parse(keys) as unknown[][]) void queryClient.invalidateQueries({ queryKey });
    };
    return live.listen(
      `/topic/quotes/${quoteId}`,
      (_data, type) => {
        if (!CHAT.has(type)) refresh();
      },
      refresh,
    );
  }, [quoteId, keys, enabled, queryClient]);
}
