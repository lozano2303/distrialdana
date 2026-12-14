import { Client, ReconnectionTimeMode } from "@stomp/stompjs";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";

import { tokens } from "../api/api";
import { useSession } from "../session/SessionProvider";
import { refreshFor, rolesChanged } from "./liveRefresh";
import { live } from "./liveTopics";
import { keys, receive, type Notice } from "./queries";

export type RealtimeStatus = "off" | "connecting" | "online";

/** El código con el que el servidor cierra la conexión de una sesión cerrada (07-api/realtime.md). */
export const SESSION_CLOSED = 4003;

/** El código cuando la sesión se cerró porque la cuenta se suspendió o se desactivó. */
export const ACCOUNT_DISABLED = 4004;

interface NotificationCreated {
  type: "notification_created";
  occurredAt: string;
  data: { notification: Notice; unreadCount: number };
}

/**
 * La conexión de tiempo real (07-api/realtime.md): STOMP en /ws con el token en el CONNECT, latidos de 10 s y
 * reconexión con espera creciente hasta 30 s. Antes de cada intento pide un token vigente, porque el servidor cierra
 * la conexión cuando el token vence. Al reconectarse, vuelve a pedir por REST lo que pudo perderse. Si el servidor cierra
 * con {@link SESSION_CLOSED} y la sesión ya no se puede renovar, se cerró en otro lado: no reconecta y queda sin sesión,
 * con el aviso; si se puede, la cerrada era una anterior de esta pestaña y solo se reconecta. Cada aviso
 * vuelve a pedir los datos que cambió (liveRefresh); si cambiaron los roles, renueva el token, que es donde van.
 * Lo demás que escucha cada pantalla (cajas, carrito) va por esta misma conexión, con {@link live}.
 */
export function useRealtime(enabled: boolean, onSessionEnded?: () => void): RealtimeStatus {
  const queryClient = useQueryClient();
  const { refreshMe } = useSession();
  const [status, setStatus] = useState<RealtimeStatus>("off");
  // En una referencia, para no reconectar si cambia quien avisa
  const ended = useRef(onSessionEnded);
  useEffect(() => {
    ended.current = onSessionEnded;
  }, [onSessionEnded]);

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
            const { type } = message.data.notification;
            receive(queryClient, message.data.notification, message.data.unreadCount);
            refreshFor(queryClient, type);
            if (rolesChanged(type)) void tokens.refresh().then((ok) => (ok ? refreshMe() : undefined));
          }
        });
        void queryClient.invalidateQueries({ queryKey: keys.all });
        live.connected(client);
      },
      onWebSocketClose: (event: CloseEvent | undefined) => {
        live.disconnected();
        const end = () => {
          void client.deactivate();
          queryClient.clear();
          tokens.endSession(event?.code === ACCOUNT_DISABLED ? "account_disabled" : "closed");
          ended.current?.();
        };
        if (event?.code === ACCOUNT_DISABLED) {
          end();
          return;
        }
        setStatus("connecting");
        if (event?.code === SESSION_CLOSED) {
          // La conexión pudo abrirse con una sesión anterior de esta pestaña (si ingresó otra vez): solo se sale si la
          // actual tampoco se puede renovar. Si se puede, la reconexión usa el token nuevo.
          void tokens.refresh().then((alive) => (alive ? undefined : end()));
        }
      },
    });
    client.activate();
    return () => {
      live.reset();
      void client.deactivate();
      setStatus("off");
    };
  }, [enabled, queryClient, refreshMe]);

  return enabled ? status : "off";
}
