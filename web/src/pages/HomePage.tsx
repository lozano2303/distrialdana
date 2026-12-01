import { Link } from "react-router";

import { useSession } from "../session/SessionProvider";
import { HomeSections } from "../site/HomeSections";
import styles from "./HomePage.module.css";

/** El inicio, mientras llega el catálogo: saluda, explica qué se puede hacer hoy y presenta a la empresa. */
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
            ? "Los avisos de tu cuenta llegan a la campana al instante. Muy pronto vas a ver aquí el catálogo y tus cotizaciones."
            : "Muy pronto vas a poder ver el catálogo, cotizar y seguir tus pedidos desde aquí."}
        </p>
        {session.status === "anonymous" && (
          <div className={styles.actions}>
            <Link to="/registro" className={styles.primary}>
              Crear cuenta
            </Link>
            <Link to="/ingresar" className={styles.secondary}>
              Ingresar
            </Link>
          </div>
        )}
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
