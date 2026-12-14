import { Link } from "react-router";

import { Button } from "../components/ui";
import { Dialog, dialogActions } from "../components/Dialog";
import { QuickReview } from "../customers/QuickReview";
import { useMyRegistration, type MyRegistration } from "../customers/queries";
import { accessOf, type Blocked } from "./queries";

const TEXT: Record<Blocked, { title: string; detail: string; link?: string }> = {
  no_business: { title: "Registra tu negocio para poder pedir", detail: "Un asesor lo revisa y te avisamos cuando esté listo.", link: "Registrar mi negocio" },
  in_review: { title: "Estamos revisando tu negocio", detail: "Cuando lo aprobemos podrás armar tu carrito." },
  closed: { title: "Revisa los datos de tu negocio", detail: "Por ahora no está aprobado. En Mi negocio está el motivo.", link: "Ir a Mi negocio" },
  no_branches: { title: "No tienes sucursales habilitadas", detail: "Escríbele a tu asesor." },
  suspended: { title: "Tu cuenta no puede apartar cajas por ahora", detail: "Escríbele a tu asesor." },
};

function BlockedDetail({ blocked, registration, onLeave }: { blocked: Blocked; registration: MyRegistration | null; onLeave?: () => void }) {
  const { detail, link } = TEXT[blocked];
  return (
    <>
      <p>{detail}</p>
      {blocked === "in_review" && registration && <QuickReview registration={registration} />}
      {link && (
        <p>
          <Link to="/mi-negocio" onClick={onLeave}>
            {link}
          </Link>
        </p>
      )}
    </>
  );
}

/** Por qué no puede agregar, al tocar el botón. */
export function BlockedDialog({ onClose }: { onClose: () => void }) {
  const { data: registration = null } = useMyRegistration();
  const { blocked } = accessOf(registration);
  // Si lo aprobaron mientras la miraba, ya no hay nada que explicar
  if (!blocked) return null;
  return (
    <Dialog title={TEXT[blocked].title} onClose={onClose}>
      <BlockedDetail blocked={blocked} registration={registration} onLeave={onClose} />
      <div className={dialogActions}>
        <Button variant="secondary" onClick={onClose}>
          Cerrar
        </Button>
      </div>
    </Dialog>
  );
}

/** Lo mismo dentro de la página del carrito. */
export function BlockedPanel({ blocked, registration }: { blocked: Blocked; registration: MyRegistration | null }) {
  return (
    <section aria-labelledby="cart-blocked">
      <h2 id="cart-blocked">{TEXT[blocked].title}</h2>
      <BlockedDetail blocked={blocked} registration={registration} />
    </section>
  );
}
