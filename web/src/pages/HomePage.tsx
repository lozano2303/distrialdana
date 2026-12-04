import { Link } from "react-router";

import { usePageMeta } from "../layout/usePageMeta";
import { useSession } from "../session/SessionProvider";
import { HomeSections } from "../site/HomeSections";
import { OrganizationData } from "../site/StructuredData";
import styles from "./HomePage.module.css";

/** El inicio: saluda, lleva al catálogo y presenta a la empresa. */
export function HomePage() {
  const { session } = useSession();
  usePageMeta({});
  return (
    <>
      <OrganizationData />
      <section className={styles.hero} aria-labelledby="inicio">
        <p className={styles.eyebrow}>Distribuidora mayorista · Huila, Colombia · Desde 1972</p>
        <h1 id="inicio" className={styles.title}>
          {session.status === "authenticated"
            ? `Hola, ${session.me.firstName ?? "de nuevo"}`
            : "Más de 50 años llevando productos a cada rincón de la región"}
        </h1>
        <p className={styles.lead}>
          {session.status === "authenticated"
            ? "Mira el catálogo con las cajas disponibles. Muy pronto vas a poder cotizar y seguir tus pedidos desde aquí."
            : "Somos Distribuciones Aldana y Cía. S. en C., una empresa colombiana fundada en Neiva, Huila, con más de cinco " +
              "décadas en la distribución mayorista de productos de consumo masivo. Atendemos tiendas, supermercados y " +
              "comercios en Huila, Caquetá, Tolima y Putumayo."}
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
  usePageMeta({ title: "Página no encontrada", noindex: true });
  return (
    <section className={styles.notFound}>
      <h1>No encontramos esta página</h1>
      <p>Puede que el enlace esté mal escrito o que la página ya no exista.</p>
      <Link to="/">Volver al inicio</Link>
    </section>
  );
}
