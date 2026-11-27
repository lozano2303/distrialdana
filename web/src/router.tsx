import type { ReactNode } from "react";
import { createBrowserRouter, Navigate } from "react-router";

import { Layout } from "./layout/Layout";
import { ActivatePage } from "./pages/ActivatePage";
import { HomePage, NotFoundPage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { RecoverPage } from "./pages/RecoverPage";
import { RegisterPage } from "./pages/RegisterPage";
import { useSession } from "./session/SessionProvider";

/** Las pantallas de entrada no tienen sentido con la sesión abierta: llevan al inicio. */
function AnonymousOnly({ children }: { children: ReactNode }) {
  const { session } = useSession();
  return session.status === "authenticated" ? <Navigate to="/" replace /> : children;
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
      { path: "*", element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
