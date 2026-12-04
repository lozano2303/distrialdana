// Buscar en todos los aliados a la vez (HU-CAT-003, HU-CAT-004 CA2), con o sin tildes: lo resuelve la API.
import { useEffect, useState } from "react";

import { ProductGrid } from "../../../catalog/CatalogParts";
import { useProducts } from "../../../catalog/queries";
import { Field, Screen } from "../../../ui/ui";

/** Espera a que la persona deje de escribir para no pedir una búsqueda por letra. */
const DEBOUNCE_MS = 300;

export default function SearchScreen() {
  const [text, setText] = useState("");
  const [q, setQ] = useState("");

  useEffect(() => {
    const timer = setTimeout(() => setQ(text.trim()), DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [text]);

  const results = useProducts({ q }, q.length > 0);

  return (
    <Screen>
      <Field
        autoCapitalize="none"
        autoCorrect={false}
        autoFocus
        label="Buscar en el catálogo"
        onChangeText={setText}
        placeholder="Nombre, referencia, marca o aliado"
        returnKeyType="search"
        value={text}
      />
      {q ? <ProductGrid empty={`No encontramos productos con “${q}”.`} query={results} /> : null}
    </Screen>
  );
}
