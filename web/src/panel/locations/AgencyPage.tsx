import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { Link, useLocation, useParams } from "react-router";

import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert } from "../../components/ui";
import { useSession } from "../../session/SessionProvider";
import { canEditLocations } from "../access";
import { panelStyles as styles } from "../PanelLayout";
import { AgencyForm } from "./AgencyForm";
import { municipalityLabel, MunicipalitySearch } from "./MunicipalitySearch";
import { byName, locationKeys, useAgency, type Agency, type Municipality } from "./queries";
import { StaffEditor } from "./StaffEditor";

/** Una agencia: sus datos y los municipios que atiende. Quien solo consulta la ve; el administrador la cambia. */
export function AgencyPage() {
  const { agencyId = "" } = useParams();
  const id = Number(agencyId);
  const agency = useAgency(id);
  const { session } = useSession();
  const location = useLocation();
  const canEdit = session.status === "authenticated" && canEditLocations(session.me);
  const created = (location.state as { created?: boolean } | null)?.created;
  // Tras un 412 se vuelve a leer la agencia y se reinicia la sección que falló; el aviso vive aquí para no perderse
  const [stale, setStale] = useState<{ where: "form" | "coverage"; count: number } | null>(null);
  const onStale = (where: "form" | "coverage") => setStale((last) => ({ where, count: (last?.count ?? 0) + 1 }));
  const staleNotice = (where: "form" | "coverage") =>
    stale?.where === where ? <Alert tone="info">Alguien cambió esta agencia mientras la editabas. Ya la recargué: revisa y vuelve a guardar.</Alert> : null;

  return (
    <>
      <p>
        <Link to="/panel/ubicaciones">← Volver a ubicaciones</Link>
      </p>
      {agency.isPending && <p>Cargando…</p>}
      {agency.isError && <ProblemAlert problem={problemOf(agency.error)} />}
      {agency.data && (
        <>
          <h1>{agency.data.agency.name}</h1>
          {canEdit ? (
            <>
              {/* La key reinicia cada sección solo tras un 412, con lo que hay ahora en el servidor */}
              <AgencyForm key={`form-${stale?.count ?? 0}`} agency={agency.data.agency} etag={agency.data.etag} onStale={() => onStale("form")}>
                {created && !stale && <Alert tone="success">Creamos la agencia. Ahora agrégale los municipios que atiende.</Alert>}
                {staleNotice("form")}
              </AgencyForm>
              <CoverageEditor
                key={`coverage-${stale?.count ?? 0}`}
                agency={agency.data.agency}
                etag={agency.data.etag}
                onStale={() => onStale("coverage")}
                notice={staleNotice("coverage")}
              />
              <StaffEditor agencyId={id} />
            </>
          ) : (
            <AgencyFacts agency={agency.data.agency} />
          )}
        </>
      )}
    </>
  );
}

export function NewAgencyPage() {
  return (
    <>
      <p>
        <Link to="/panel/ubicaciones">← Volver a ubicaciones</Link>
      </p>
      <h1>Nueva agencia</h1>
      <AgencyForm />
    </>
  );
}

function AgencyFacts({ agency }: { agency: Agency }) {
  return (
    <section className={styles.panel} aria-labelledby="agency-facts">
      <h2 id="agency-facts">Datos de la agencia</h2>
      <dl className={styles.facts}>
        <dt>Queda en</dt>
        <dd>{agency.municipalityName}</dd>
        <dt>Sede principal</dt>
        <dd>{agency.isHeadquarters ? "Sí" : "No"}</dd>
        <dt>Estado</dt>
        <dd>{agency.isActive ? "Activa" : "Inactiva"}</dd>
      </dl>
      <h3>Municipios que atiende ({agency.coverage.length})</h3>
      {agency.coverage.length === 0 ? (
        <p className={styles.muted}>Esta agencia todavía no atiende municipios.</p>
      ) : (
        <ul className={styles.coverage}>
          {[...agency.coverage].sort(byName).map((municipality) => (
            <li key={municipality.municipalityId} className={styles.chip} style={{ paddingRight: "var(--space-3)" }}>
              {municipalityLabel(municipality)}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

/**
 * Los municipios que atiende la agencia. Se arma la lista nueva y se guarda entera (PUT): un municipio de otra agencia
 * pasa a esta, y uno que se quita queda fuera de cobertura. Antes de guardar se muestra qué cambia.
 */
function CoverageEditor({
  agency,
  etag,
  onStale,
  notice,
}: {
  agency: Agency;
  etag: string;
  onStale: () => void;
  notice: ReactNode;
}) {
  const queryClient = useQueryClient();
  const [selected, setSelected] = useState<Municipality[]>(agency.coverage);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const original = new Set(agency.coverage.map((municipality) => municipality.municipalityId));
  const current = new Set(selected.map((municipality) => municipality.municipalityId));
  const added = selected.filter((municipality) => !original.has(municipality.municipalityId));
  const removed = agency.coverage.filter((municipality) => !current.has(municipality.municipalityId));
  const moved = added.filter((municipality) => municipality.agencyId && municipality.agencyId !== agency.agencyId);

  const add = (municipality: Municipality) => setSelected((list) => [...list, municipality]);
  const remove = (municipalityId: number) => setSelected((list) => list.filter((municipality) => municipality.municipalityId !== municipalityId));

  const save = async () => {
    setBusy(true);
    setProblem(null);
    setDone(null);
    const { error } = await api.locations.PUT("/agencies/{agencyId}/coverage", {
      params: { path: { agencyId: agency.agencyId }, header: etag ? { "If-Match": etag } : undefined },
      body: { municipalityIds: selected.map((municipality) => municipality.municipalityId) },
    });
    setBusy(false);
    if (error) {
      const failure = problemOf(error);
      if (failure.status === 412) {
        await queryClient.invalidateQueries({ queryKey: locationKeys.agency(agency.agencyId) });
        onStale();
      } else setProblem(failure);
      return;
    }
    // La cobertura cambia también a las agencias de donde salieron los municipios y lo que responde el buscador
    await queryClient.invalidateQueries({ queryKey: ["locations"] });
    setDone("Guardamos la cobertura.");
  };

  const pending = added.length + removed.length > 0;

  return (
    <section className={styles.panel} aria-labelledby="agency-coverage">
      <h2 id="agency-coverage">Municipios que atiende ({selected.length})</h2>
      {notice}
      {done && <Alert tone="success">{done}</Alert>}
      <ProblemAlert problem={problem} />
      {!agency.isActive ? (
        <p className={styles.muted}>Una agencia inactiva no atiende municipios. Actívala para cambiar su cobertura.</p>
      ) : (
        <>
          {selected.length === 0 ? (
            <p className={styles.muted}>Todavía no atiende municipios. Búscalos abajo para agregarlos.</p>
          ) : (
            <ul className={styles.coverage} aria-label="Municipios que atiende">
              {[...selected].sort(byName).map((municipality) => (
                <li key={municipality.municipalityId} className={`${styles.chip} ${original.has(municipality.municipalityId) ? "" : styles.chipNew}`}>
                  {municipalityLabel(municipality)}
                  <button type="button" onClick={() => remove(municipality.municipalityId)} aria-label={`Quitar ${municipalityLabel(municipality)}`}>
                    ×
                  </button>
                </li>
              ))}
            </ul>
          )}

          <MunicipalitySearch
            label="Agregar un municipio"
            renderItem={(municipality) => {
              const included = current.has(municipality.municipalityId);
              const other = municipality.agencyId && municipality.agencyId !== agency.agencyId ? municipality.agencyName : null;
              return (
                <div className={styles.resultRow}>
                  <span>
                    {municipalityLabel(municipality)}
                    {other && <small className={styles.muted}> · hoy lo atiende {other}</small>}
                    {!municipality.agencyId && <small className={styles.muted}> · fuera de cobertura</small>}
                  </span>
                  <Button
                    variant="secondary"
                    disabled={included}
                    onClick={() => add(municipality)}
                    aria-label={included ? `${municipalityLabel(municipality)} ya está` : `Agregar ${municipalityLabel(municipality)}`}
                  >
                    {included ? "Ya está" : "Agregar"}
                  </Button>
                </div>
              );
            }}
          />

          {pending && (
            <div aria-live="polite">
              <h3>Al guardar</h3>
              <ul className={styles.changes}>
                {added.length > 0 && (
                  <li>
                    Agregas {added.length === 1 ? "1 municipio" : `${added.length} municipios`}.
                  </li>
                )}
                {moved.map((municipality) => (
                  <li key={municipality.municipalityId}>
                    {municipality.name} pasa de {municipality.agencyName} a {agency.name}.
                  </li>
                ))}
                {removed.length > 0 && (
                  <li>
                    {removed.map((municipality) => municipality.name).join(", ")} {removed.length === 1 ? "queda" : "quedan"} fuera de cobertura.
                  </li>
                )}
              </ul>
              <div className={styles.actions}>
                <Button onClick={save} disabled={busy}>
                  {busy ? "Guardando…" : "Guardar la cobertura"}
                </Button>
                <Button variant="ghost" onClick={() => setSelected(agency.coverage)} disabled={busy}>
                  Descartar
                </Button>
              </div>
            </div>
          )}
        </>
      )}
    </section>
  );
}
