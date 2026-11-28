import type { ReactNode } from "react";
import { Link } from "react-router";

import type { Me } from "../session/SessionProvider";
import { useSession } from "../session/SessionProvider";

/**
 * Una pantalla que pide un rol. Sin él muestra "No tienes acceso", nunca una página en blanco. Esconder no es proteger:
 * el servidor revisa el permiso en cada ruta (RNF-SEG-07). Va dentro de RequireSession.
 */
export function RequireRole({ allow, children }: { allow: (me: Me) => boolean; children: ReactNode }) {
  const { session } = useSession();
  if (session.status !== "authenticated") return null;
  return allow(session.me) ? children : <NoAccess />;
}

export function NoAccess() {
  return (
    <section style={{ textAlign: "center", padding: "var(--space-8) 0" }}>
      <h1>No tienes acceso a esta sección</h1>
      <p>Si crees que deberías verla, pídele a un administrador que revise tus roles.</p>
      <Link to="/">Volver al inicio</Link>
    </section>
  );
}
