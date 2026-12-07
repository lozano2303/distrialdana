import type { ReactNode } from "react";
import { Navigate, useLocation } from "react-router";

import { tokens } from "../api/api";
import { useSession } from "./SessionProvider";

/**
 * Las pantallas que piden sesión. Sin ella lleva a ingresar y, al entrar, vuelve aquí. Si la sesión se cerró en el
 * servidor (desde otro dispositivo, por ejemplo), lo avisa. El marco no pinta las rutas mientras la sesión carga, así
 * que aquí ya se sabe si hay o no.
 */
export function RequireSession({ children }: { children: ReactNode }) {
  const { session } = useSession();
  const location = useLocation();
  if (session.status !== "authenticated") {
    const notice = tokens.sessionEnded ? "Tu sesión se cerró. Vuelve a ingresar." : undefined;
    return <Navigate to="/ingresar" replace state={{ from: location.pathname, notice }} />;
  }
  return children;
}
