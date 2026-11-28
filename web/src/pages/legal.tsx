import type { SecuritySchemas } from "@distrialdana/api-client";
import { useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type LegalDocument = SecuritySchemas["LegalDocument"];

/** Los documentos legales vigentes: se aceptan al crear la cuenta, con correo o con Google. */
export function useLegalDocuments(enabled = true) {
  return useQuery({
    queryKey: ["legal-documents"],
    queryFn: async () => {
      const { data, error } = await api.security.GET("/legal-documents/current");
      if (!data) throw problemOf(error);
      return data.items;
    },
    enabled,
    staleTime: 5 * 60_000,
  });
}

/** "Acepto la política…, la autorización… y los términos…", cada uno con su enlace. */
export function AcceptanceText({ documents, pending }: { documents: LegalDocument[] | undefined; pending: boolean }) {
  return (
    <span>
      Acepto{" "}
      {(documents ?? []).map((d, i, all) => (
        <span key={d.legalDocumentId}>
          <a href={d.contentUrl} target="_blank" rel="noreferrer">
            {d.title}
          </a>
          {i < all.length - 2 ? ", " : i === all.length - 2 ? " y " : ""}
        </span>
      ))}
      {pending && "los documentos legales"}.
    </span>
  );
}
