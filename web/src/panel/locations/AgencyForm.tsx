import type { LocationsSchemas, Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent, type ReactNode } from "react";
import { useNavigate } from "react-router";

import { api, problemOf } from "../../api/api";
import { Alert, Button, checkClass, ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { municipalityLabel, MunicipalitySearch } from "./MunicipalitySearch";
import { locationKeys, type Agency } from "./queries";

interface Place {
  municipalityId: number;
  label: string;
}

/**
 * Crear una agencia (sin {@code agency}) o cambiarla. Una agencia no se borra: se desactiva. Los errores de negocio
 * (nombre repetido, otra sede principal, desactivar con cobertura) se explican aquí mismo.
 */
export function AgencyForm({
  agency,
  etag,
  onStale,
  children,
}: {
  agency?: Agency;
  etag?: string;
  onStale?: () => void;
  children?: ReactNode;
}) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [name, setName] = useState(agency?.name ?? "");
  const [place, setPlace] = useState<Place | null>(agency ? { municipalityId: agency.municipalityId, label: agency.municipalityName } : null);
  const [choosing, setChoosing] = useState(!agency);
  const [isHeadquarters, setHeadquarters] = useState(agency?.isHeadquarters ?? false);
  const [isActive, setActive] = useState(agency?.isActive ?? true);
  const [errors, setErrors] = useState<{ name?: string; place?: string }>({});
  const [problem, setProblem] = useState<Problem | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const changed =
    !agency ||
    name.trim() !== agency.name ||
    place?.municipalityId !== agency.municipalityId ||
    isHeadquarters !== agency.isHeadquarters ||
    isActive !== agency.isActive;

  const fail = (error: unknown) => {
    const failure = problemOf(error);
    if (failure.code === "agency_name_taken") setErrors({ name: failure.detail ?? failure.title });
    else if (failure.code === "unknown_municipality") setErrors({ place: failure.detail ?? failure.title });
    else if (failure.status === 412 && agency) {
      void queryClient.invalidateQueries({ queryKey: locationKeys.agency(agency.agencyId) }).then(() => onStale?.());
    } else setProblem(failure);
  };

  const save = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    setDone(null);
    const found = { name: name.trim() ? undefined : "Escribe el nombre de la agencia.", place: place ? undefined : "Elige el municipio donde queda." };
    setErrors(found);
    if (found.name || found.place || !place) return;
    setBusy(true);
    if (!agency) {
      const { data, error } = await api.locations.POST("/agencies", {
        body: { name: name.trim(), municipalityId: place.municipalityId, isHeadquarters },
      });
      setBusy(false);
      if (!data) return fail(error);
      await queryClient.invalidateQueries({ queryKey: locationKeys.agencies });
      navigate(`/panel/ubicaciones/${data.agencyId}`, { state: { created: true } });
      return;
    }
    // Solo lo que cambió: AgencyPatch deja igual lo que no viene
    const patch: LocationsSchemas["AgencyPatch"] = {};
    if (name.trim() !== agency.name) patch.name = name.trim();
    if (place.municipalityId !== agency.municipalityId) patch.municipalityId = place.municipalityId;
    if (isHeadquarters !== agency.isHeadquarters) patch.isHeadquarters = isHeadquarters;
    if (isActive !== agency.isActive) patch.isActive = isActive;
    const { data, error, response } = await api.locations.PATCH("/agencies/{agencyId}", {
      params: { path: { agencyId: agency.agencyId }, header: etag ? { "If-Match": etag } : undefined },
      body: patch,
    });
    setBusy(false);
    if (!data) return fail(error);
    queryClient.setQueryData(locationKeys.agency(agency.agencyId), { agency: data, etag: response.headers.get("ETag") ?? "" });
    await queryClient.invalidateQueries({ queryKey: locationKeys.agencies });
    setDone("Guardamos la agencia.");
  };

  return (
    <section className={styles.panel} aria-labelledby="agency-form">
      <h2 id="agency-form">{agency ? "Datos de la agencia" : "Nueva agencia"}</h2>
      {children}
      {done && <Alert tone="success">{done}</Alert>}
      <ProblemAlert problem={problem} />
      <form onSubmit={save} noValidate>
        <TextField label="Nombre" maxLength={80} value={name} onChange={(event) => setName(event.target.value)} error={errors.name} />
        <div className={styles.field}>
          {place && !choosing ? (
            <p>
              <strong>Queda en:</strong> {place.label}{" "}
              <Button variant="ghost" onClick={() => setChoosing(true)}>
                Cambiar
              </Button>
            </p>
          ) : (
            <MunicipalitySearch
              label="Municipio donde queda"
              renderItem={(municipality) => (
                <div className={styles.resultRow}>
                  <span>{municipalityLabel(municipality)}</span>
                  <Button
                    variant="secondary"
                    onClick={() => {
                      setPlace({ municipalityId: municipality.municipalityId, label: municipality.name });
                      setChoosing(false);
                      setErrors((current) => ({ ...current, place: undefined }));
                    }}
                    aria-label={`Elegir ${municipalityLabel(municipality)}`}
                  >
                    Elegir
                  </Button>
                </div>
              )}
            />
          )}
          {errors.place && (
            <p className={styles.fieldError} role="alert">
              {errors.place}
            </p>
          )}
        </div>
        <label className={checkClass}>
          <input type="checkbox" checked={isHeadquarters} onChange={(event) => setHeadquarters(event.target.checked)} />
          Es la sede principal
        </label>
        {agency && (
          <label className={checkClass}>
            <input type="checkbox" checked={isActive} onChange={(event) => setActive(event.target.checked)} />
            Activa
          </label>
        )}
        {agency && agency.isActive && !isActive && (
          <Alert tone="info">Para desactivarla, primero pasa sus municipios a otra agencia. La sede principal no se desactiva.</Alert>
        )}
        <div className={styles.actions}>
          <Button type="submit" disabled={busy || !changed}>
            {busy ? "Guardando…" : agency ? "Guardar los cambios" : "Crear la agencia"}
          </Button>
        </div>
      </form>
    </section>
  );
}
