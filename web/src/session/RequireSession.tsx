import type { ReactNode } from "react";
import { Navigate } from "react-router";

import { endedNotice } from "./endedNotice";
import { useSession } from "./SessionProvider";

/**
 * Las pantallas que piden sesión. Sin ella lleva a ingresar (y al entrar, al inicio). Si la sesión se cerró en el
 * servidor (desde otro dispositivo, por ejemplo), lo avisa. El marco no pinta las rutas mientras la sesión carga, así
 * que aquí ya se sabe si hay o no.
 */
export function RequireSession({ children }: { children: ReactNode }) {
  const { session } = useSession();
  if (session.status !== "authenticated") {
    return <Navigate to="/ingresar" replace state={endedNotice()} />;
  }
  return children;
}
