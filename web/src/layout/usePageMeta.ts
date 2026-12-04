import { useEffect } from "react";

import { defaultDescription, pageTitle } from "../site/seo";

type PageMeta = {
  /** Sin título, el del inicio. */
  title?: string;
  /** Sin descripción, la de la empresa. */
  description?: string;
  /** Para la sesión, la cuenta, el panel, la búsqueda y lo que no existe. */
  noindex?: boolean;
  /** Cuando la página muestra "no encontrada" en su lugar: esa pone lo suyo. */
  skip?: boolean;
};

function metaTag(name: string) {
  let tag = document.head.querySelector<HTMLMetaElement>(`meta[name="${name}"]`);
  if (!tag) {
    tag = document.createElement("meta");
    tag.name = name;
    document.head.append(tag);
  }
  return tag;
}

/**
 * El título y la descripción de la página, y si se indexa. Cambia las etiquetas fijas de index.html en lugar de
 * agregar otras: así el HTML que llega sin JavaScript y el de la página ya cargada dicen lo mismo.
 */
export function usePageMeta({ title, description, noindex = false, skip = false }: PageMeta) {
  useEffect(() => {
    if (skip) return;
    document.title = pageTitle(title);
    metaTag("description").content = description ?? defaultDescription;
  }, [title, description, skip]);

  useEffect(() => {
    if (!noindex || skip) return;
    const robots = metaTag("robots");
    robots.content = "noindex";
    return () => robots.remove();
  }, [noindex, skip]);
}
