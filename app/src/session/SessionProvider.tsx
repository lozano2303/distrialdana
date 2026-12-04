import { AJAX, type SecuritySchemas } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import * as SecureStore from "expo-secure-store";
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";

import { api, problemOf, tokens } from "../api/api";
import { CLIENT_HEADERS } from "./tokenStore";

export type Me = SecuritySchemas["Me"];

/**
 * - loading: recuperando la sesión guardada.
 * - offline: hay sesión guardada pero no se pudo renovar por falta de red.
 * - anonymous: no hay sesión; va a ingresar.
 */
export type Session =
  | { status: "loading"; me: null }
  | { status: "offline"; me: null }
  | { status: "anonymous"; me: null }
  | { status: "authenticated"; me: Me };

interface SessionApi {
  session: Session;
  login(email: string, password: string): Promise<void>;
  logout(): Promise<void>;
  /** Vuelve a intentar recuperar la sesión guardada (después de quedarse sin red). */
  retry(): Promise<void>;
}

const SessionContext = createContext<SessionApi | null>(null);

/** La cuenta con el token que ya hay en memoria. */
async function currentSession(): Promise<Session> {
  const { data } = await api.security.GET("/me");
  return data ? { status: "authenticated", me: data } : { status: "anonymous", me: null };
}

/** Recupera la sesión con el token de renovación guardado en el dispositivo. */
async function restoreSession(): Promise<Session> {
  if (await tokens.refresh()) {
    return currentSession();
  }
  // Si el token sigue guardado, la renovación falló por la red, no porque la sesión terminara
  const saved = await SecureStore.getItemAsync("refreshToken");
  return saved ? { status: "offline", me: null } : { status: "anonymous", me: null };
}

/** Al abrir, recupera la sesión con el token guardado en el dispositivo; si no hay, la persona va a ingresar. */
export function SessionProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [session, setSession] = useState<Session>({ status: "loading", me: null });

  const loadMe = useCallback(async () => {
    setSession(await currentSession());
  }, []);

  useEffect(() => {
    let active = true;
    void restoreSession().then((restored) => {
      if (active) setSession(restored);
    });
    // Si la renovación falla más adelante (por ejemplo, la sesión se cerró en otro equipo), queda sin sesión
    const unsubscribe = tokens.subscribe((token) => {
      if (!token) setSession({ status: "anonymous", me: null });
    });
    return () => {
      active = false;
      unsubscribe();
      tokens.stop();
    };
  }, []);

  const login = useCallback(
    async (email: string, password: string) => {
      const { data, error } = await api.security.POST("/auth/login", {
        params: { header: CLIENT_HEADERS },
        body: { email, password },
      });
      if (!data) throw problemOf(error);
      await tokens.start(data);
      await loadMe();
    },
    [loadMe],
  );

  const logout = useCallback(async () => {
    // Si no hay red, igual se cierra en el dispositivo; la sesión del servidor vence sola
    await api.security.POST("/auth/logout", { params: { header: AJAX } }).catch(() => undefined);
    await tokens.clear();
    queryClient.clear();
    setSession({ status: "anonymous", me: null });
  }, [queryClient]);

  const retry = useCallback(async () => {
    setSession({ status: "loading", me: null });
    setSession(await restoreSession());
  }, []);

  const value = useMemo(() => ({ session, login, logout, retry }), [session, login, logout, retry]);
  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): SessionApi {
  const context = useContext(SessionContext);
  if (!context) throw new Error("useSession va dentro de SessionProvider");
  return context;
}
