import { useNavigate } from "react-router";

import { useSession } from "./SessionProvider";

/**
 * Cierra la sesión y lleva a ingresar con el aviso. Lo usan el encabezado y Mi cuenta. Primero se va a ingresar
 * (signingOut deja pasar a AnonymousOnly mientras tanto): si se cerrara antes, RequireSession redirigiría solo, sin
 * el aviso, desde las pantallas que piden sesión. Ya cerrada, la marca se quita: si quedara, volver a ingresar desde
 * esa misma página dejaría a la persona en el formulario.
 */
export function useSignOut() {
  const { logout } = useSession();
  const navigate = useNavigate();
  return async () => {
    const notice = "Cerraste la sesión.";
    await navigate("/ingresar", { state: { notice, signingOut: true } });
    try {
      await logout();
    } catch {
      // Sin red, la sesión igual se cierra en esta página (logout borra los tokens): no hay nada más que mostrar
    } finally {
      // Siempre se quita la marca, también si falló: si quedara, el siguiente ingreso se quedaría en el formulario
      await navigate("/ingresar", { replace: true, state: { notice } });
    }
  };
}
