import { act } from "@testing-library/react";

import { live, type LiveConnection } from "../notifications/liveTopics";

/** Una conexión en vivo falsa: guarda quién escucha cada destino y entrega lo que mande la prueba. */
export function fakeLive() {
  const open = new Map<string, (frame: { body: string }) => void>();
  const log: string[] = [];
  const connection: LiveConnection = {
    subscribe(destination, onFrame) {
      log.push(`+ ${destination}`);
      open.set(destination, onFrame);
      return {
        unsubscribe: () => {
          log.push(`- ${destination}`);
          open.delete(destination);
        },
      };
    },
  };
  return {
    log,
    destinations: () => [...open.keys()],
    connect: () => act(() => live.connected(connection)),
    drop: () => act(() => (open.clear(), live.disconnected())),
    send: (destination: string, type: string, data: object) =>
      act(() => open.get(destination)?.({ body: JSON.stringify({ type, occurredAt: new Date().toISOString(), data }) })),
  };
}
