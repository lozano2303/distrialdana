import { useEffect, useId, useState, type ReactNode } from "react";

import { problemOf } from "../../api/api";
import { ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { useMunicipalities, type Municipality } from "./queries";

/** Espera a que la persona deje de escribir, para no pedir un municipio por cada letra. */
function useDebounced(value: string, ms = 250) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return debounced;
}

/**
 * Un buscador de municipios: con o sin tildes, desde 2 letras. Cada resultado se pinta con {@code renderItem}, que
 * decide qué se puede hacer con él (elegirlo, agregarlo a la cobertura o solo ver quién lo atiende).
 */
export function MunicipalitySearch({
  label,
  hint,
  renderItem,
}: {
  label: string;
  hint?: string;
  renderItem: (municipality: Municipality) => ReactNode;
}) {
  const [q, setQ] = useState("");
  const term = useDebounced(q);
  const results = useMunicipalities(term);
  const listId = useId();
  const searching = term.trim().length >= 2;

  return (
    <div>
      <TextField
        label={label}
        type="search"
        value={q}
        onChange={(event) => setQ(event.target.value)}
        hint={hint ?? "Escribe al menos 2 letras; no importan las tildes."}
        aria-controls={listId}
        autoComplete="off"
      />
      <div id={listId} aria-live="polite">
        {results.isError && <ProblemAlert problem={problemOf(results.error)} />}
        {searching && results.data?.length === 0 && <p className={styles.muted}>No encontramos municipios con "{term.trim()}".</p>}
        {searching && results.data && results.data.length > 0 && (
          <ul className={styles.results}>
            {results.data.map((municipality) => (
              <li key={municipality.municipalityId}>{renderItem(municipality)}</li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}

export function municipalityLabel(municipality: Pick<Municipality, "name" | "departmentName">): string {
  return `${municipality.name}, ${municipality.departmentName}`;
}
