import { Client, ReconnectionTimeMode } from "@stomp/stompjs";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";

import { tokens } from "../api/api";
import { keys, receive, type Notice } from "./queries";

export type RealtimeStatus = "off" | "connecting" | "online";

/** El código con el que el servidor cierra la conexión de una sesión cerrada (07-api/realtime.md). */
export const SESSION_CLOSED = 4003;

interface NotificationCreated {
  type: "notification_created";
  occurredAt: string;
  data: { notification: Notice; unreadCount: number };
}

/**
 * La conexión de tiempo real (07-api/realtime.md): STOMP en /ws con el token en el CONNECT, latidos de 10 s y
 * reconexión con espera creciente hasta 30 s. Antes de cada intento pide un token vigente, porque el servidor cierra
 * la conexión cuando el token vence. Al reconectarse, vuelve a pedir por REST lo que pudo perderse. Si el servidor cierra
 * con {@link SESSION_CLOSED}, la sesión se cerró en otro lado: no reconecta y queda sin sesión, con el aviso.
 */
export function useRealtime(enabled: boolean): RealtimeStatus {
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<RealtimeStatus>("off");

  useEffect(() => {
    if (!enabled) {
      return;
    }
    const scheme = window.location.protocol === "https:" ? "wss:" : "ws:";
    const client = new Client({
      brokerURL: `${scheme}//${window.location.host}/ws`,
      heartbeatIncoming: 10_000,
      heartbeatOutgoing: 10_000,
      reconnectDelay: 1_000,
      maxReconnectDelay: 30_000,
      reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
      beforeConnect: async (c) => {
        setStatus("connecting");
        const token = await tokens.fresh();
        c.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {};
      },
      onConnect: () => {
        setStatus("online");
        client.subscribe("/user/queue/notifications", (frame) => {
          const message = JSON.parse(frame.body) as NotificationCreated;
          if (message.type === "notification_created") {
            receive(queryClient, message.data.notification, message.data.unreadCount);
          }
        });
        void queryClient.invalidateQueries({ queryKey: keys.all });
      },
      onWebSocketClose: (event: CloseEvent | undefined) => {
        if (event?.code === SESSION_CLOSED) {
          void client.deactivate();
          queryClient.clear();
          tokens.endSession();
          return;
        }
        setStatus("connecting");
      },
    });
    client.activate();
    return () => {
      void client.deactivate();
      setStatus("off");
    };
  }, [enabled, queryClient]);

  return enabled ? status : "off";
}
