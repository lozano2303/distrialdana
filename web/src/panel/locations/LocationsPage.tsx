import { Link } from "react-router";

import { problemOf } from "../../api/api";
import { ProblemAlert } from "../../components/ui";
import { useSession } from "../../session/SessionProvider";
import { canEditLocations } from "../access";
import { panelStyles as styles } from "../PanelLayout";
import { municipalityLabel, MunicipalitySearch } from "./MunicipalitySearch";
import { useAgencies } from "./queries";

/** HU-LOC-001: las agencias con su cobertura y qué agencia atiende un municipio. Cambiarlas es del administrador. */
export function LocationsPage() {
  const { session } = useSession();
  const agencies = useAgencies();
  const canEdit = session.status === "authenticated" && canEditLocations(session.me);

  return (
    <>
      <div className={styles.titleRow}>
        <h1>Ubicaciones</h1>
        {canEdit && (
          <Link to="/panel/ubicaciones/nueva" className={styles.buttonLink}>
            Nueva agencia
          </Link>
        )}
      </div>

      <section className={styles.panel} aria-labelledby="who-serves">
        <h2 id="who-serves">¿Qué agencia atiende…?</h2>
        <MunicipalitySearch
          label="Municipio"
          renderItem={(municipality) => (
            <div className={styles.resultRow}>
              <span>{municipalityLabel(municipality)}</span>
              {municipality.agencyId ? (
                <Link to={`/panel/ubicaciones/${municipality.agencyId}`}>{municipality.agencyName}</Link>
              ) : (
                <span className={`${styles.badge} ${styles.warn}`}>Fuera de cobertura</span>
              )}
            </div>
          )}
        />
      </section>

      <h2>Agencias</h2>
      {agencies.isError && <ProblemAlert problem={problemOf(agencies.error)} />}
      {agencies.isPending && <p>Cargando…</p>}
      {agencies.data?.length === 0 && <p className={styles.muted}>Todavía no hay agencias.</p>}
      {agencies.data && agencies.data.length > 0 && (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Agencia</th>
                <th scope="col">Queda en</th>
                <th scope="col">Estado</th>
                <th scope="col">Municipios que atiende</th>
              </tr>
            </thead>
            <tbody>
              {agencies.data.map((agency) => (
                <tr key={agency.agencyId}>
                  <td>
                    <Link to={`/panel/ubicaciones/${agency.agencyId}`}>{agency.name}</Link>
                    {agency.isHeadquarters && (
                      <>
                        {" "}
                        <span className={`${styles.badge} ${styles.active}`}>Sede principal</span>
                      </>
                    )}
                  </td>
                  <td>{agency.municipalityName}</td>
                  <td>
                    <span className={`${styles.badge} ${agency.isActive ? styles.active : styles.neutral}`}>
                      {agency.isActive ? "Activa" : "Inactiva"}
                    </span>
                  </td>
                  <td>{agency.coverage.length}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}
