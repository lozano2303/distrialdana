import type { ReactNode } from "react";
import { Navigate, useLocation } from "react-router";

import { useSession } from "./SessionProvider";

/**
 * Las pantallas que piden sesión. Sin ella lleva a ingresar y, al entrar, vuelve aquí. El marco no pinta las rutas
 * mientras la sesión carga, así que aquí ya se sabe si hay o no.
 */
export function RequireSession({ children }: { children: ReactNode }) {
  const { session } = useSession();
  const location = useLocation();
  if (session.status !== "authenticated") {
    return <Navigate to="/ingresar" replace state={{ from: location.pathname }} />;
  }
  return children;
}
