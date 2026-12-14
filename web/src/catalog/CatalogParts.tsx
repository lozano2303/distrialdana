import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Link, useNavigate } from "react-router";

import { problemOf } from "../api/api";
import { CardAction, useHoldsProduct } from "../cart/AddToCart";
import { BranchLine } from "../cart/Branch";
import { Button, ProblemAlert } from "../components/ui";
import styles from "./Catalog.module.css";
import type { ProductSummary, useProducts } from "./queries";

/**
 * La caja de búsqueda del catálogo (HU-CAT-003): sin tildes ni mayúsculas, palabra por palabra, lo resuelve la API.
 * La tecla "/" la enfoca desde cualquier parte de la página, salvo que se esté escribiendo en otro campo. Quien la
 * usa con un valor inicial le pone {@code key}, para que se reinicie si ese valor cambia.
 */
export function SearchBox({ initial = "" }: { initial?: string }) {
  const [q, setQ] = useState(initial);
  const navigate = useNavigate();
  const input = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      const typing = target?.closest("input, textarea, select, [contenteditable='true']");
      if (event.key === "/" && !typing && !event.ctrlKey && !event.metaKey && !event.altKey) {
        event.preventDefault();
        input.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const term = q.trim();
    if (term) navigate(`/buscar?${new URLSearchParams({ q: term })}`);
  };

  return (
    <form role="search" className={styles.search} onSubmit={submit}>
      <svg className={styles.searchIcon} width={18} height={18} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" aria-hidden="true">
        <circle cx="11" cy="11" r="7" />
        <path d="m20 20-3.5-3.5" />
      </svg>
      <input
        ref={input}
        type="search"
        aria-label="Buscar en el catálogo"
        placeholder="Busca un producto, una marca o un aliado"
        value={q}
        onChange={(event) => setQ(event.target.value)}
        maxLength={80}
        enterKeyHint="search"
        className={styles.searchInput}
      />
      {!q && (
        <kbd className={styles.searchHint} aria-hidden="true">
          /
        </kbd>
      )}
    </form>
  );
}

/** Las migas de pan: el último paso es donde está la persona y no lleva enlace. */
export function Breadcrumbs({ items }: { items: { label: string; to?: string }[] }) {
  return (
    <nav aria-label="Migas de pan" className={styles.breadcrumbs}>
      <ol>
        {items.map((item, i) => (
          <li key={`${item.label}-${i}`}>
            {item.to ? (
              <Link to={item.to}>{item.label}</Link>
            ) : (
              <span aria-current="page">{item.label}</span>
            )}
          </li>
        ))}
      </ol>
    </nav>
  );
}

/** El detalle de un producto, abierto en una presentación si se da (la misma URL que usa la app de campo). */
export const productPath = (slug: string, presentationId?: string | null) =>
  presentationId ? `/producto/${slug}?${new URLSearchParams({ presentacion: presentationId })}` : `/producto/${slug}`;

/**
 * La tarjeta de un producto (E1 de 12-ux-ui/catalog-redesign.md): la imagen sobre verde claro con las miniaturas de
 * las otras presentaciones, la categoría, la marca con la caja y cuántas presentaciones hay. No gira. Toda la tarjeta
 * lleva al detalle (el enlace la cubre); las miniaturas son enlaces aparte, encima, que abren esa presentación, y
 * abajo va el botón de agregar. Sin precios: los pone el asesor.
 */
function ProductCard({ product }: { product: ProductSummary }) {
  const count = product.presentationCount;
  // Si las cajas que faltan las tiene este cliente, para él no está agotado
  const holds = useHoldsProduct(product.slug);
  const soldOut = product.soldOut && !holds;
  return (
    <div className={styles.card}>
      <span className={styles.cardImage}>
        {product.mainImageUrl ? <img src={product.mainImageUrl} alt="" loading="lazy" /> : <PlaceholderImage />}
      </span>
      <Link
        to={productPath(product.slug)}
        className={styles.cardLink}
        aria-label={[product.name, product.brandName, soldOut ? "agotado" : null].filter(Boolean).join(", ")}
      >
        <span className={styles.cardBody}>
          <span className={styles.cardTag}>{[product.categoryName, product.segmentName].join(" · ")}</span>
          <span className={styles.cardName}>{product.name}</span>
          <span className={styles.cardBrand}>
            {product.mainUnitsPerBox ? `${product.brandName} · Caja × ${product.mainUnitsPerBox}` : product.brandName}
          </span>
          <span className={styles.cardFoot}>
            <span>{count === 1 ? "1 presentación" : `${count} presentaciones`}</span>
            {soldOut && <span className={styles.soldOut}>Agotado</span>}
          </span>
        </span>
      </Link>
      <CardAction product={product} />
      <Thumbnails product={product} />
    </div>
  );
}

/**
 * Las miniaturas de las otras presentaciones, sobre el borde derecho de la imagen: hasta 3, o 2 y "+N" con las que
 * faltan. La misma regla de la app de campo (navigation-map.md#app-de-campo).
 */
function Thumbnails({ product }: { product: ProductSummary }) {
  const { presentationCount: count, presentationImages: images } = product;
  // Las otras presentaciones: la de la imagen principal ya se ve
  const others = count - (product.mainPresentationId ? 1 : 0);
  if (count <= 1 || others <= 0 || images.length === 0) return null;
  const shown = images.length === others && others <= 3 ? images : images.slice(0, 2);
  const rest = others - shown.length;
  return (
    <span className={styles.thumbnails}>
      {shown.map((image, index) => (
        <Link
          key={image.presentationId}
          to={productPath(product.slug, image.presentationId)}
          className={styles.thumbnail}
          aria-label={`Ver la presentación ${index + 1} de ${count} de ${product.name}`}
        >
          <img src={image.url} alt="" loading="lazy" />
        </Link>
      ))}
      {rest > 0 && (
        <span className={`${styles.thumbnail} ${styles.thumbnailMore}`} aria-label={`${rest} presentaciones más`}>
          +{rest}
        </span>
      )}
    </span>
  );
}

export function PlaceholderImage() {
  return (
    <svg className={styles.placeholder} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.5} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M21 8 12 3 3 8v8l9 5 9-5z" />
      <path d="m3 8 9 5 9-5M12 13v8" />
    </svg>
  );
}

/** La lista de productos con su total, sus estados y "Cargar más". */
export function ProductGrid({ products, empty }: { products: ReturnType<typeof useProducts>; empty: ReactNode }) {
  if (products.isError) return <ProblemAlert problem={problemOf(products.error)} />;
  if (products.isPending) return <GridSkeleton />;
  const items = products.data.pages.flatMap((page) => page.items);
  const total = products.data.pages[0]?.page.totalElements ?? 0;
  if (items.length === 0) return <p className={styles.empty}>{empty}</p>;
  return (
    <>
      <BranchLine />
      <p className={styles.count} aria-live="polite">
        {total === 1 ? "1 producto" : `${total.toLocaleString("es-CO")} productos`}
      </p>
      <ul aria-label="Productos" className={styles.grid} aria-busy={products.isFetching}>
        {items.map((product) => (
          <li key={product.productId}>
            <ProductCard product={product} />
          </li>
        ))}
      </ul>
      {products.hasNextPage && (
        <div className={styles.more}>
          <Button variant="secondary" onClick={() => products.fetchNextPage()} disabled={products.isFetchingNextPage}>
            {products.isFetchingNextPage ? "Cargando…" : "Cargar más"}
          </Button>
        </div>
      )}
    </>
  );
}

export function GridSkeleton({ count = 8 }: { count?: number }) {
  return (
    <ul className={styles.grid} aria-hidden="true">
      {Array.from({ length: count }, (_, i) => (
        <li key={i} className={styles.skeleton} />
      ))}
    </ul>
  );
}
