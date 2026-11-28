import type { ReactNode } from "react";
import { createBrowserRouter, Navigate, useLocation } from "react-router";

import { AccountPage } from "./account/AccountPage";
import { EmailSection } from "./account/EmailSection";
import { PasswordSection } from "./account/PasswordSection";
import { ProfileSection } from "./account/ProfileSection";
import { SessionsSection } from "./account/SessionsSection";
import { Layout } from "./layout/Layout";
import { ActivatePage } from "./pages/ActivatePage";
import { HomePage, NotFoundPage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { RecoverPage } from "./pages/RecoverPage";
import { RegisterPage } from "./pages/RegisterPage";
import { RequireSession } from "./session/RequireSession";
import { useSession } from "./session/SessionProvider";

/**
 * Las pantallas de entrada no tienen sentido con la sesión abierta: llevan a donde iba la persona (RequireSession
 * deja la ruta en from) o al inicio. Al ingresar, este guard actúa antes que la pantalla, así que él decide a dónde.
 */
function AnonymousOnly({ children }: { children: ReactNode }) {
  const { session } = useSession();
  const location = useLocation();
  const state = location.state as { from?: string; signingOut?: boolean } | null;
  return session.status === "authenticated" && !state?.signingOut ? <Navigate to={state?.from ?? "/"} replace /> : children;
}

// Las rutas de 12-ux-ui/navigation-map.md que ya tienen pantalla
export const routes = [
  {
    element: <Layout />,
    children: [
      { index: true, element: <HomePage /> },
      { path: "ingresar", element: <AnonymousOnly><LoginPage /></AnonymousOnly> },
      { path: "registro", element: <AnonymousOnly><RegisterPage /></AnonymousOnly> },
      { path: "activar", element: <AnonymousOnly><ActivatePage /></AnonymousOnly> },
      { path: "recuperar", element: <AnonymousOnly><RecoverPage /></AnonymousOnly> },
      {
        path: "cuenta",
        element: <RequireSession><AccountPage /></RequireSession>,
        children: [
          { index: true, element: <Navigate to="datos" replace /> },
          { path: "datos", element: <ProfileSection /> },
          { path: "contrasena", element: <PasswordSection /> },
          { path: "correo", element: <EmailSection /> },
          { path: "sesiones", element: <SessionsSection /> },
          // El enlace de los avisos de cuenta bloqueada y contraseña cambiada (SecurityNotices); ya hay avisos guardados con él
          { path: "seguridad", element: <Navigate to="/cuenta/sesiones" replace /> },
        ],
      },
      { path: "*", element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
