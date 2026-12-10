import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";

import { problemOf } from "../../api/api";
import { Button, ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";

export interface Option {
  id: string;
  label: string;
  detail?: string;
}

const MIN_LENGTH = 2;
const WAIT_MS = 300;

/**
 * Buscar algo por su nombre y escogerlo, para filtrar por su id sin pegarlo (HU-SEC-005 CA5). Busca desde dos letras,
 * cuando se deja de escribir, y muestra hasta cinco opciones.
 */
export function PickByName({
  label,
  queryKey,
  search,
  onPick,
}: {
  label: string;
  queryKey: readonly unknown[];
  search: (text: string) => Promise<Option[]>;
  onPick: (option: Option) => void;
}) {
  const [text, setText] = useState("");
  const [wanted, setWanted] = useState("");
  useEffect(() => {
    const timer = setTimeout(() => setWanted(text.trim()), WAIT_MS);
    return () => clearTimeout(timer);
  }, [text]);

  const results = useQuery({
    queryKey: [...queryKey, wanted],
    queryFn: () => search(wanted),
    enabled: wanted.length >= MIN_LENGTH,
    staleTime: 60_000,
  });

  return (
    <div className={styles.pick}>
      <TextField
        label={label}
        type="search"
        value={text}
        onChange={(event) => setText(event.target.value)}
        // Escape cierra los resultados
        onKeyDown={(event) => {
          if (event.key === "Escape") setText("");
        }}
        autoComplete="off"
      />
      {results.isError && <ProblemAlert problem={problemOf(results.error)} />}
      {wanted.length >= MIN_LENGTH && results.data && (
        <ul className={styles.picks} aria-label={`Resultados para ${label.toLowerCase()}`}>
          {results.data.length === 0 && <li className={styles.muted}>Nada con "{wanted}".</li>}
          {results.data.slice(0, 5).map((option) => (
            <li key={option.id}>
              <Button variant="ghost" onClick={() => onPick(option)}>
                {option.label}
                {option.detail && <small className={styles.muted}>{option.detail}</small>}
              </Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
