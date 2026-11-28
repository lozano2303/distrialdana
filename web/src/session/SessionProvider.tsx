import type { SecuritySchemas } from "@distrialdana/api-client";
import { AJAX } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";

import { api, problemOf, tokens } from "../api/api";

export type Me = SecuritySchemas["Me"];

type Session =
  | { status: "loading"; me: null }
  | { status: "anonymous"; me: null }
  | { status: "authenticated"; me: Me };

interface SessionApi {
  session: Session;
  login(email: string, password: string): Promise<void>;
  /** Entrar con el token de identidad que dio Google; la primera vez, con los documentos que aceptó. */
  loginWithGoogle(idToken: string, acceptedDocumentIds?: number[]): Promise<void>;
  logout(): Promise<void>;
  /** Vuelve a leer la cuenta, por ejemplo después de cambiar el nombre o el correo. */
  refreshMe(): Promise<void>;
}

const SessionContext = createContext<SessionApi | null>(null);

/** La sesión de la web: al cargar intenta renovarla con la cookie; si no hay, la persona no ha ingresado. */
export function SessionProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [session, setSession] = useState<Session>({ status: "loading", me: null });

  const loadMe = useCallback(async () => {
    const { data } = await api.security.GET("/me");
    setSession(data ? { status: "authenticated", me: data } : { status: "anonymous", me: null });
  }, []);

  useEffect(() => {
    let active = true;
    void tokens.refresh().then((ok) => {
      if (!active) return;
      if (ok) void loadMe();
      else setSession({ status: "anonymous", me: null });
    });
    // Si la renovación falla más adelante (por ejemplo, la sesión se cerró en otro equipo), queda sin sesión
    const unsubscribe = tokens.subscribe((token) => {
      if (!token) setSession({ status: "anonymous", me: null });
    });
    return () => {
      active = false;
      unsubscribe();
    };
  }, [loadMe]);

  const login = useCallback(
    async (email: string, password: string) => {
      const { data, error } = await api.security.POST("/auth/login", {
        params: { header: AJAX },
        body: { email, password },
      });
      if (!data) throw problemOf(error);
      tokens.set(data.accessToken, data.expiresIn);
      await loadMe();
    },
    [loadMe],
  );

  const loginWithGoogle = useCallback(
    async (idToken: string, acceptedDocumentIds?: number[]) => {
      const { data, error } = await api.security.POST("/auth/google", {
        params: { header: AJAX },
        body: acceptedDocumentIds ? { idToken, acceptedDocumentIds } : { idToken },
      });
      if (!data) throw problemOf(error);
      tokens.set(data.accessToken, data.expiresIn);
      await loadMe();
    },
    [loadMe],
  );

  const logout = useCallback(async () => {
    try {
      await api.security.POST("/auth/logout", { params: { header: AJAX } });
    } finally {
      tokens.clear();
      queryClient.clear();
    }
  }, [queryClient]);

  const value = useMemo(
    () => ({ session, login, loginWithGoogle, logout, refreshMe: loadMe }),
    [session, login, loginWithGoogle, logout, loadMe],
  );
  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): SessionApi {
  const value = useContext(SessionContext);
  if (!value) throw new Error("useSession va dentro de SessionProvider");
  return value;
}
