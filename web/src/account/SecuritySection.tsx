import { EmailSection } from "./EmailSection";
import { PasswordSection } from "./PasswordSection";
import { SessionsSection } from "./SessionsSection";

/**
 * Cuenta > Seguridad: la contraseña, el correo con el que se entra y las sesiones abiertas, juntos. Es el enlace de
 * los avisos de seguridad (12-ux-ui/navigation-map.md).
 */
export function SecuritySection() {
  return (
    <>
      <PasswordSection />
      <EmailSection />
      <SessionsSection />
    </>
  );
}
