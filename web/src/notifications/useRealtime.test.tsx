import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { tokens } from "../api/api";
import { live } from "./liveTopics";
import { ACCOUNT_DISABLED, SESSION_CLOSED, useRealtime } from "./useRealtime";

// Un cliente STOMP falso: guarda la configuración para simular lo que hace el servidor
const stomp = vi.hoisted(() => ({
  config: null as null | { onWebSocketClose: (event?: { code: number }) => void; onConnect: () => void },
  deactivate: vi.fn(async () => undefined),
  onMessage: null as null | ((frame: { body: string }) => void),
  destinations: [] as string[],
}));

const session = vi.hoisted(() => ({ refreshMe: vi.fn(async () => undefined) }));
vi.mock("../session/SessionProvider", () => ({ useSession: () => session }));

vi.mock("@stomp/stompjs", () => ({
  ReconnectionTimeMode: { EXPONENTIAL: 1 },
  Client: class {
    constructor(config: typeof stomp.config) {
      stomp.config = config;
    }
    activate() {}
    deactivate = stomp.deactivate;
    subscribe(destination: string, handler: (frame: { body: string }) => void) {
      stomp.destinations.push(destination);
      if (destination === "/user/queue/notifications") stomp.onMessage = handler;
      return { unsubscribe: () => undefined };
    }
  },
}));

/** Lo que manda el servidor cuando se crea un aviso de ese tipo. */
function notice(type: string) {
  return {
    body: JSON.stringify({
      type: "notification_created",
      occurredAt: "2026-12-09T10:00:00Z",
      data: {
        notification: { notificationId: "n1", type, title: "Aviso", body: "Texto", read: false, createdAt: "2026-12-09T10:00:00Z" },
        unreadCount: 1,
      },
    }),
  };
}

function wrapper(queryClient: QueryClient) {
  return ({ children }: { children: ReactNode }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
}

describe("useRealtime", () => {
  afterEach(() => tokens.clear());

  it("si el servidor cierra con 4003 y la sesión ya no se renueva, no reconecta y queda sin sesión para avisar", async () => {
    const queryClient = new QueryClient();
    queryClient.setQueryData(["algo"], "de la sesión");
    tokens.set("actual", 900);
    const refresh = vi.spyOn(tokens, "refresh").mockResolvedValue(false);
    const onSessionEnded = vi.fn();
    renderHook(() => useRealtime(true, onSessionEnded), { wrapper: wrapper(queryClient) });

    stomp.config!.onWebSocketClose({ code: SESSION_CLOSED });

    // Quien la usa lleva a ingresar con el aviso, aunque esté en una página pública
    await vi.waitFor(() => expect(onSessionEnded).toHaveBeenCalled());
    refresh.mockRestore();

    expect(stomp.deactivate).toHaveBeenCalled();
    expect(tokens.current).toBeNull();
    expect(tokens.sessionEnded).toBe(true);
    expect(queryClient.getQueryData(["algo"])).toBeUndefined();
  });

  it("si cierra con 4003 una sesión vieja de la pestaña, pero la actual sigue abierta, no la saca", async () => {
    // Pasa si la conexión se abrió con una sesión y la pestaña ingresó de nuevo: "cerrar todas las demás" cierra la
    // vieja y el servidor corta esa conexión (pruebas E2E, repaso)
    stomp.deactivate.mockClear();
    tokens.set("de la sesión nueva", 900);
    const refresh = vi.spyOn(tokens, "refresh").mockResolvedValue(true);
    const onSessionEnded = vi.fn();
    renderHook(() => useRealtime(true, onSessionEnded), { wrapper: wrapper(new QueryClient()) });

    stomp.config!.onWebSocketClose({ code: SESSION_CLOSED });

    await vi.waitFor(() => expect(refresh).toHaveBeenCalled());
    await Promise.resolve();
    expect(onSessionEnded).not.toHaveBeenCalled();
    expect(stomp.deactivate).not.toHaveBeenCalled();
    expect(tokens.sessionEnded).toBe(false);
    refresh.mockRestore();
  });

  it("si cierra con 4004, la cuenta se suspendió: queda sin sesión con ese motivo", () => {
    tokens.set("actual", 900);
    renderHook(() => useRealtime(true), { wrapper: wrapper(new QueryClient()) });

    stomp.config!.onWebSocketClose({ code: ACCOUNT_DISABLED });

    expect(tokens.current).toBeNull();
    expect(tokens.endReason).toBe("account_disabled");
  });

  it("con el token vencido (4001) sigue reconectando", () => {
    tokens.set("actual", 900);
    stomp.deactivate.mockClear();
    renderHook(() => useRealtime(true), { wrapper: wrapper(new QueryClient()) });

    stomp.config!.onWebSocketClose({ code: 4001 });

    expect(stomp.deactivate).not.toHaveBeenCalled();
    expect(tokens.current).toBe("actual");
  });

  it("los demás temas van por la misma conexión y vuelven al reconectarse", () => {
    const again = vi.fn();
    const stop = live.listen("/topic/prueba", () => undefined, again);
    const { unmount } = renderHook(() => useRealtime(true), { wrapper: wrapper(new QueryClient()) });
    stomp.destinations = [];
    stomp.config!.onConnect();
    expect(stomp.destinations).toContain("/topic/prueba");
    expect(again).not.toHaveBeenCalled();

    stomp.config!.onWebSocketClose({ code: 4001 });
    stomp.destinations = [];
    stomp.config!.onConnect();
    expect(stomp.destinations).toContain("/topic/prueba");
    expect(again).toHaveBeenCalledTimes(1);
    unmount();
    stop();
  });

  it("un aviso de negocio aprobado vuelve a pedir Mi negocio", () => {
    const queryClient = new QueryClient();
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");
    renderHook(() => useRealtime(true), { wrapper: wrapper(queryClient) });
    stomp.config!.onConnect();
    invalidate.mockClear();

    stomp.onMessage!(notice("business_registration_approved"));

    expect(invalidate).toHaveBeenCalledWith({ queryKey: ["customers", "my-registration"] });
  });

  it("si cambian los roles, renueva el token y vuelve a leer la cuenta", async () => {
    const refresh = vi.spyOn(tokens, "refresh").mockResolvedValue(true);
    session.refreshMe.mockClear();
    renderHook(() => useRealtime(true), { wrapper: wrapper(new QueryClient()) });
    stomp.config!.onConnect();

    stomp.onMessage!(notice("roles_changed"));

    expect(refresh).toHaveBeenCalled();
    await vi.waitFor(() => expect(session.refreshMe).toHaveBeenCalled());
    refresh.mockRestore();
  });
});
