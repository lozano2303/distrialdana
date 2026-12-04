import { AJAX, type SecuritySchemas } from "@distrialdana/api-client";
import NetInfo from "@react-native-community/netinfo";
import { useQueryClient } from "@tanstack/react-query";
import * as SecureStore from "expo-secure-store";
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";

import { api, problemOf, tokens } from "../api/api";
import { CLIENT_HEADERS } from "./tokenStore";

export type Me = SecuritySchemas["Me"];

/**
 * - loading: recuperando la sesión guardada.
 * - offline: hay sesión guardada pero no se pudo renovar por falta de red, y no hay perfil guardado para entrar.
 * - anonymous: no hay sesión; va a ingresar.
 * - authenticated: con {@code offline}, entró sin red con el último perfil guardado
 *   (12-ux-ui/interaction-patterns.md#sin-internet-app-de-campo).
 */
export type Session =
  | { status: "loading"; me: null }
  | { status: "offline"; me: null }
  | { status: "anonymous"; me: null }
  | { status: "authenticated"; me: Me; offline?: boolean };

/** El último perfil, para entrar sin internet: solo el nombre, el correo y los roles. */
const PROFILE_KEY = "profile";

async function saveProfile(me: Me): Promise<void> {
  const { userId, email, firstName, lastName, roles } = me;
  await SecureStore.setItemAsync(PROFILE_KEY, JSON.stringify({ userId, email, firstName, lastName, roles }));
}

async function savedProfile(): Promise<Me | null> {
  const saved = await SecureStore.getItemAsync(PROFILE_KEY);
  if (!saved) return null;
  try {
    const profile = JSON.parse(saved) as Pick<Me, "userId" | "email" | "firstName" | "lastName" | "roles">;
    return { ...profile, emailVerified: true, userType: "internal" };
  } catch {
    return null;
  }
}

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
  if (!data) return { status: "anonymous", me: null };
  await saveProfile(data);
  return { status: "authenticated", me: data };
}

/** Recupera la sesión con el token de renovación guardado en el dispositivo. */
async function restoreSession(): Promise<Session> {
  if (await tokens.refresh()) {
    return currentSession();
  }
  // Si el token sigue guardado, la renovación falló por la red, no porque la sesión terminara: entra con el último
  // perfil, para usar el catálogo descargado
  const saved = await SecureStore.getItemAsync("refreshToken");
  if (!saved) return { status: "anonymous", me: null };
  const profile = await savedProfile();
  return profile ? { status: "authenticated", me: profile, offline: true } : { status: "offline", me: null };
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

  // Si entró sin red, al volver la red renueva la sesión sin que la persona lo note
  const offlineEntry = session.status === "authenticated" && session.offline === true;
  useEffect(() => {
    if (!offlineEntry) return;
    let active = true;
    const unsubscribe = NetInfo.addEventListener((state) => {
      if (state.isConnected === false || state.isInternetReachable === false) return;
      void restoreSession().then((restored) => {
        if (active && restored.status === "authenticated" && !restored.offline) setSession(restored);
      });
    });
    return () => {
      active = false;
      unsubscribe();
    };
  }, [offlineEntry]);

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
    await SecureStore.deleteItemAsync(PROFILE_KEY);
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
