import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { tokens } from "../api/api";
import { SESSION_CLOSED, useRealtime } from "./useRealtime";

// Un cliente STOMP falso: guarda la configuración para simular lo que hace el servidor
const stomp = vi.hoisted(() => ({
  config: null as null | { onWebSocketClose: (event?: { code: number }) => void },
  deactivate: vi.fn(async () => undefined),
}));

vi.mock("@stomp/stompjs", () => ({
  ReconnectionTimeMode: { EXPONENTIAL: 1 },
  Client: class {
    constructor(config: typeof stomp.config) {
      stomp.config = config;
    }
    activate() {}
    deactivate = stomp.deactivate;
  },
}));

function wrapper(queryClient: QueryClient) {
  return ({ children }: { children: ReactNode }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
}

describe("useRealtime", () => {
  afterEach(() => tokens.clear());

  it("si el servidor cierra con 4003, no reconecta y queda sin sesión para avisar", () => {
    const queryClient = new QueryClient();
    queryClient.setQueryData(["algo"], "de la sesión");
    tokens.set("actual", 900);
    renderHook(() => useRealtime(true), { wrapper: wrapper(queryClient) });

    stomp.config!.onWebSocketClose({ code: SESSION_CLOSED });

    expect(stomp.deactivate).toHaveBeenCalled();
    expect(tokens.current).toBeNull();
    expect(tokens.sessionEnded).toBe(true);
    expect(queryClient.getQueryData(["algo"])).toBeUndefined();
  });

  it("con el token vencido (4001) sigue reconectando", () => {
    tokens.set("actual", 900);
    stomp.deactivate.mockClear();
    renderHook(() => useRealtime(true), { wrapper: wrapper(new QueryClient()) });

    stomp.config!.onWebSocketClose({ code: 4001 });

    expect(stomp.deactivate).not.toHaveBeenCalled();
    expect(tokens.current).toBe("actual");
  });
});
