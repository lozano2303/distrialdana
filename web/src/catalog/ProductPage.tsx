import { useState } from "react";
import { Link, useParams, useSearchParams } from "react-router";

import { problemOf } from "../api/api";
import { AddPresentation } from "../cart/AddToCart";
import { BranchLine } from "../cart/Branch";
import { useCart } from "../cart/CartProvider";
import { availableText, heldBoxes } from "../cart/queries";
import { useLiveStock } from "../cart/useLiveStock";
import { ProblemAlert } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";
import { useSession } from "../session/SessionProvider";
import styles from "./Catalog.module.css";
import { Breadcrumbs, PlaceholderImage } from "./CatalogParts";
import { lineSlug } from "./lines";
import { useLines, usePartners, useProductPage, useProductStock, type Presentation, type Product, type ProductImage } from "./queries";

/**
 * HU-CAT-002: el detalle de un producto y sus presentaciones (/producto/{slug}). Sin sesión solo se ve lo agotado;
 * el cliente ve las cajas de la agencia de su sucursal y agrega al carrito la presentación escogida (HU-QUO-001).
 */
export function ProductPage() {
  const slug = useParams().slug ?? "";
  const { session } = useSession();
  const signedIn = session.status === "authenticated";
  const { agency, canShop } = useCart();
  const product = useProductPage(slug, signedIn, agency.id, agency.ready);
  const setStock = useProductStock(slug, signedIn, agency.id);
  // El detalle trae la marca; el aliado y su línea salen de las listas, que ya suelen estar en caché
  const partners = usePartners();
  const lines = useLines();
  const [params, setParams] = useSearchParams();
  // La imagen tocada que no es de una presentación (una general del producto); escoger una presentación la quita
  const [imageId, setImageId] = useState<number>();
  usePageMeta({
    title: product.data ? `${product.data.name} | Catálogo` : "Catálogo",
    description: product.data ? `${product.data.name}, de ${product.data.brand.name}, en el catálogo de Distrialdana.` : undefined,
    noindex: product.data === null,
  });

  if (product.isError) return <ProblemAlert problem={problemOf(product.error)} />;
  if (product.isPending) return <p className={styles.empty}>Cargando…</p>;
  if (product.data === null) return <ProductNotFound />;

  const p = product.data;
  // ?presentacion= trae la referencia; desde la tarjeta llega el id, y también sirve
  const wanted = params.get("presentacion");
  const selected = p.presentations.find((candidate) => candidate.reference === wanted || candidate.presentationId === wanted);
  // Con una sola no hay nada que escoger
  const toAdd = selected ?? (p.presentations.length === 1 ? p.presentations[0] : undefined);
  const choose = (presentation: Presentation, image?: number) => {
    setImageId(image);
    const next = new URLSearchParams(params);
    next.set("presentacion", presentation.reference);
    setParams(next, { replace: true });
  };
  const partner = partners.data?.find((candidate) => candidate.brands.some((b) => b.brandId === p.brand.brandId));
  const line = partner && lines.data?.find((l) => l.lineId === partner.lineId);

  return (
    <>
      <Breadcrumbs
        items={[
          { label: "Catálogo", to: "/catalogo" },
          ...(line ? [{ label: line.name, to: `/catalogo/${lineSlug(line)}` }] : []),
          ...(partner ? [{ label: partner.name, to: `/aliados/${partner.partnerId}` }] : []),
          { label: p.name },
        ]}
      />
      <article className={styles.detail}>
        <Gallery
          product={p}
          selected={selected}
          imageId={imageId}
          onImage={(image) => {
            const owner = p.presentations.find((candidate) => candidate.presentationId === image.presentationId);
            if (owner) choose(owner, image.imageId);
            else setImageId(image.imageId);
          }}
        />
        <div className={styles.detailInfo}>
          <h1 className={styles.detailTitle}>{p.name}</h1>
          <p className={styles.detailBrand}>{partner ? `${partner.name} · ${p.brand.name}` : p.brand.name}</p>

          <BranchLine />
          <h2 className={styles.detailSubtitle}>Presentaciones</h2>
          <ul className={styles.presentations}>
            {p.presentations.map((presentation) => (
              <PresentationItem
                key={presentation.presentationId}
                presentation={presentation}
                selected={presentation === selected}
                onSelect={() => choose(presentation)}
                onBoxes={(boxes) => setStock(presentation.presentationId, boxes)}
              />
            ))}
          </ul>
          {!signedIn && <SignInHint />}
          {toAdd && <AddPresentation key={toAdd.presentationId} presentation={toAdd} slug={p.slug} />}
          {!toAdd && canShop && p.presentations.some((candidate) => !candidate.soldOut) && (
            <p className={styles.chooseHint}>Escoge una presentación para agregarla al carrito.</p>
          )}

          {p.description && <p className={styles.description}>{p.description}</p>}
        </div>
      </article>
    </>
  );
}

/** La ficha de una presentación: un botón que la escoge y cambia la imagen (E3). La escogida se ve en verde oscuro. */
function PresentationItem({
  presentation,
  selected,
  onSelect,
  onBoxes,
}: {
  presentation: Presentation;
  selected: boolean;
  onSelect: () => void;
  /** Cambiaron sus cajas mientras la mira. */
  onBoxes: (availableBoxes: number) => void;
}) {
  const id = `presentation-${presentation.presentationId}`;
  // Llega según quién mira y qué sucursal escogió; si no llega, no se dice ningún número
  const boxes = presentation.availableBoxes;
  const { state, agency } = useCart();
  useLiveStock(agency.id, presentation.presentationId, onBoxes);
  const allYours = presentation.soldOut && heldBoxes(state?.cart, presentation.presentationId) > 0;
  return (
    <li aria-labelledby={id}>
      <button type="button" aria-pressed={selected} onClick={onSelect} className={styles.presentation}>
      <span className={styles.presentationMain}>
        <span id={id} className={styles.presentationName}>
          {presentation.shortName}
        </span>
        <span className={styles.presentationPack}>{[`Caja × ${presentation.unitsPerBox}`, presentation.packaging].filter(Boolean).join(" · ")}</span>
        <span className={styles.presentationRef}>Ref. {presentation.reference}</span>
      </span>
      {allYours ? (
        <span className={styles.available}>Ya llevas todas las cajas disponibles</span>
      ) : presentation.soldOut ? (
        <span className={styles.soldOut}>Agotado</span>
      ) : (
        boxes != null && <span className={styles.available}>{availableText(boxes)}</span>
      )}
      </button>
    </li>
  );
}

/** Sin sesión: lleva a ingresar (y al entrar, al inicio, como todo ingreso). */
function SignInHint() {
  return (
    <p className={styles.signInHint}>
      <Link to="/ingresar">Ingresa para ver cuántas cajas hay</Link>
    </p>
  );
}

/**
 * La imagen grande y sus miniaturas. Cada miniatura es una presentación o una imagen general del producto; la grande es
 * la tocada, si no la de la presentación escogida y, si esa no tiene imagen propia, la principal.
 */
function Gallery({
  product,
  selected,
  imageId,
  onImage,
}: {
  product: Product;
  selected?: Presentation;
  imageId?: number;
  onImage: (image: ProductImage) => void;
}) {
  const images = [...product.images].sort((a, b) => a.sortOrder - b.sortOrder);
  const main =
    images.find((image) => image.imageId === imageId) ??
    (selected && images.find((image) => image.presentationId === selected.presentationId)) ??
    images[0];
  return (
    <div className={styles.gallery}>
      <div className={styles.galleryMain}>{main ? <img src={main.url} alt={product.name} /> : <PlaceholderImage />}</div>
      {images.length > 1 && (
        <div className={styles.thumbs} role="group" aria-label="Imágenes">
          {images.map((image, i) => (
            <button
              key={image.imageId}
              type="button"
              className={styles.thumb}
              aria-pressed={image === main}
              aria-label={`Imagen ${i + 1} de ${images.length}`}
              onClick={() => onImage(image)}
            >
              <img src={image.url} alt="" />
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

function ProductNotFound() {
  return (
    <section className={styles.notFound}>
      <h1>No encontramos el producto</h1>
      <p>Puede que ya no esté en el catálogo o que el enlace esté mal escrito.</p>
      <Link to="/catalogo">Ver el catálogo</Link>
    </section>
  );
}
