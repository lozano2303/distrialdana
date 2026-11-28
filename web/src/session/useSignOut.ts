import { useNavigate } from "react-router";

import { useSession } from "./SessionProvider";

/**
 * Cierra la sesión y lleva a ingresar con el aviso. Lo usan el encabezado y Mi cuenta. Primero se va a ingresar
 * (signingOut deja pasar a AnonymousOnly mientras tanto): si se cerrara antes, RequireSession redirigiría solo, sin
 * el aviso, desde las pantallas que piden sesión.
 */
export function useSignOut() {
  const { logout } = useSession();
  const navigate = useNavigate();
  return async () => {
    await navigate("/ingresar", { state: { notice: "Cerraste la sesión.", signingOut: true } });
    await logout();
  };
}
