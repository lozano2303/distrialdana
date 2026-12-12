import { useState } from "react";
import type { UseFormRegisterReturn } from "react-hook-form";

import { Button, TextField } from "../components/ui";
import { MunicipalitySearch, municipalityLabel } from "../panel/locations/MunicipalitySearch";
import { panelStyles } from "../panel/PanelLayout";
import styles from "./Business.module.css";

type Props = {
  legend: string;
  municipalitySearchLabel: string;
  address: UseFormRegisterReturn;
  neighborhood: UseFormRegisterReturn;
  errors?: { address?: { message?: string }; neighborhood?: { message?: string }; municipalityId?: { message?: string } };
  municipalityName: string;
  latitude: number | null;
  /** La ubicación guardada es de la dirección que había antes de editar. */
  oldLocation?: boolean;
  onMunicipality: (id: number, name: string) => void;
  onLocation: (latitude: number | null, longitude: number | null) => void;
  onRemove?: () => void;
};

/**
 * Una sucursal: dirección, municipio y, si está en el negocio con el celular, la ubicación del GPS. Los mismos campos
 * al registrar el negocio, al editar una sucursal y al agregar otra (HU-CUS-002 CA3 y HU-CUS-005 CA3).
 */
export function BranchFields({
  legend,
  municipalitySearchLabel,
  address,
  neighborhood,
  errors,
  municipalityName,
  latitude,
  oldLocation = false,
  onMunicipality,
  onLocation,
  onRemove,
}: Props) {
  const [gps, setGps] = useState<string | null>(null);

  const locate = () => {
    if (!("geolocation" in navigator)) {
      setGps("Este equipo no tiene ubicación.");
      return;
    }
    setGps("Buscando la ubicación…");
    navigator.geolocation.getCurrentPosition(
      (position) => {
        onLocation(Number(position.coords.latitude.toFixed(6)), Number(position.coords.longitude.toFixed(6)));
        setGps("Guardamos la ubicación de este punto.");
      },
      () => setGps("No pudimos tomar la ubicación. Revisa el permiso del navegador o sigue sin ella."),
      { enableHighAccuracy: true, timeout: 15_000 },
    );
  };

  return (
    <fieldset className={styles.branch}>
      <legend>{legend}</legend>
      <TextField label="Dirección" autoComplete="street-address" error={errors?.address?.message} {...address} />
      <TextField label="Barrio" hint="Opcional." error={errors?.neighborhood?.message} {...neighborhood} />
      {municipalityName ? (
        <div className={styles.chosen}>
          <span>
            Municipio: <strong>{municipalityName}</strong>
          </span>
          <Button variant="ghost" onClick={() => onMunicipality(0, "")}>
            Cambiar
          </Button>
        </div>
      ) : (
        <>
          <MunicipalitySearch
            label={municipalitySearchLabel}
            renderItem={(municipality) => (
              <div className={panelStyles.resultRow}>
                <span>{municipalityLabel(municipality)}</span>
                <Button
                  variant="secondary"
                  aria-label={`Elegir ${municipalityLabel(municipality)}`}
                  onClick={() => onMunicipality(municipality.municipalityId, municipalityLabel(municipality))}
                >
                  Elegir
                </Button>
              </div>
            )}
          />
          {errors?.municipalityId?.message && <p className={styles.fieldError}>{errors.municipalityId.message}</p>}
        </>
      )}
      <div className={styles.actions}>
        <Button variant="secondary" onClick={locate}>
          {latitude === null ? "Usar la ubicación de este celular" : "Tomar la ubicación otra vez"}
        </Button>
        {latitude !== null && (
          <Button
            variant="ghost"
            onClick={() => {
              onLocation(null, null);
              setGps("Quitamos la ubicación.");
            }}
          >
            Quitar la ubicación
          </Button>
        )}
        {onRemove && (
          <Button variant="ghost" onClick={onRemove}>
            Quitar esta sucursal
          </Button>
        )}
      </div>
      {oldLocation && (
        <p className={panelStyles.muted}>
          La ubicación guardada es la de antes. Si ya estás en la dirección nueva, tómala otra vez; si no, quítala.
        </p>
      )}
      {gps && (
        <p className={panelStyles.muted} role="status">
          {gps}
        </p>
      )}
    </fieldset>
  );
}
