import { tokens } from "../api/api";

/** El aviso de la pantalla de ingreso cuando la sesión terminó en el servidor. */
export interface EndedNotice {
  notice: string;
  tone: "info" | "error";
}

export function endedNotice(): EndedNotice | undefined {
  switch (tokens.endReason) {
    case "account_disabled":
      return {
        notice: "Tu cuenta fue suspendida o desactivada. Si crees que es un error, comunícate con nosotros.",
        tone: "error",
      };
    case "reauth_failed":
      return {
        notice:
          "Escribiste mal la contraseña varias veces, así que cerramos esta sesión y tu cuenta quedó bloqueada unos minutos. Si no fuiste tú, cambia tu contraseña.",
        tone: "error",
      };
    case "closed":
      return { notice: "Tu sesión se cerró. Vuelve a ingresar.", tone: "info" };
    default:
      return undefined;
  }
}
