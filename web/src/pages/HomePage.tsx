import { Link } from "react-router";

import { useSession } from "../session/SessionProvider";
import { HomeSections } from "../site/HomeSections";
import styles from "./HomePage.module.css";

/** El inicio: saluda, lleva al catálogo y presenta a la empresa. */
export function HomePage() {
  const { session } = useSession();
  return (
    <>
      <section className={styles.hero} aria-labelledby="inicio">
        <p className={styles.eyebrow}>Distribuidora mayorista · Huila</p>
        <h1 id="inicio" className={styles.title}>
          {session.status === "authenticated" ? `Hola, ${session.me.firstName ?? "de nuevo"}` : "Tus pedidos, más fáciles"}
        </h1>
        <p className={styles.lead}>
          {session.status === "authenticated"
            ? "Mira el catálogo con las cajas disponibles. Muy pronto vas a poder cotizar y seguir tus pedidos desde aquí."
            : "Mira el catálogo de nuestros aliados. Muy pronto vas a poder cotizar y seguir tus pedidos desde aquí."}
        </p>
        <div className={styles.actions}>
          <Link to="/catalogo" className={styles.primary}>
            Ver catálogo
          </Link>
          {session.status === "anonymous" && (
            <Link to="/registro" className={styles.secondary}>
              Crear cuenta
            </Link>
          )}
        </div>
      </section>
      <HomeSections />
    </>
  );
}

export function NotFoundPage() {
  return (
    <section className={styles.notFound}>
      <h1>No encontramos esta página</h1>
      <p>Puede que el enlace esté mal escrito o que la página ya no exista.</p>
      <Link to="/">Volver al inicio</Link>
    </section>
  );
}
