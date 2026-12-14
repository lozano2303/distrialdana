import { useState } from "react";
import { Link } from "react-router";

import type { Presentation, ProductSummary } from "../catalog/queries";
import { Button } from "../components/ui";
import { BoxStepper, parseBoxes } from "./BoxStepper";
import styles from "./Cart.module.css";
import { useCart } from "./CartProvider";
import { boxesText, heldBoxes } from "./queries";

const ALL_YOURS = "Ya llevas todas las cajas disponibles";

/**
 * Cuántas cajas y "Agregar", en el detalle del producto (C2). La API cuenta como ocupadas también las del cliente: si
 * está agotada pero las tiene él, se dice en tono neutro.
 */
export function AddPresentation({ presentation, slug }: { presentation: Presentation; slug: string }) {
  const { canShop, state, add, rejectBoxes } = useCart();
  const [text, setText] = useState("1");
  if (!canShop) return null;
  const { presentationId, shortName, soldOut, availableBoxes } = presentation;
  const inCart = state?.cart.items.find((item) => item.presentationId === presentationId)?.boxes ?? 0;
  const held = heldBoxes(state?.cart, presentationId);
  const boxes = parseBoxes(text);
  if (soldOut && inCart === 0) return null;

  return (
    <div className={styles.add}>
      {soldOut ? (
        held > 0 && <p className={styles.allYours}>{ALL_YOURS}</p>
      ) : (
        <BoxStepper name={shortName} text={text} max={availableBoxes ?? undefined} onStep={(next) => setText(String(next))} onType={setText}>
          <Button
            onClick={() => {
              if (boxes === null) return rejectBoxes();
              setText("1");
              void add({ presentationId, slug, boxes });
            }}
          >
            {boxes === null ? "Agregar" : `Agregar ${boxesText(boxes)}`}
          </Button>
        </BoxStepper>
      )}
      {inCart > 0 && (
        <p className={styles.inCart}>
          <span aria-hidden="true">✓ </span>
          {boxesText(inCart)} en tu carrito{held === 0 && ", sin apartar"} · <Link to="/carrito">Ver carrito</Link>
        </p>
      )}
    </div>
  );
}

/** Si lo agotado de un producto es porque este cliente tiene las cajas apartadas. */
export function useHoldsProduct(slug: string): boolean {
  const { state } = useCart();
  return state?.cart.items.some((item) => item.productSlug === slug && item.status === "reserved") ?? false;
}

/**
 * El pie de la tarjeta: "+ caja" si hay una sola presentación; con varias, "Escoger presentación", para no agregar la
 * que no era. Va al lado del enlace de la tarjeta, no dentro.
 */
export function CardAction({ product }: { product: ProductSummary }) {
  const { canShop, state, add } = useCart();
  const holds = useHoldsProduct(product.slug);
  if (!canShop || product.presentationCount === 0) return null;
  const inCart = state?.cart.items.filter((item) => item.productSlug === product.slug).reduce((sum, item) => sum + item.boxes, 0) ?? 0;
  const single = product.presentationCount === 1;
  if (product.soldOut && inCart === 0) return null;

  return (
    <div className={styles.cardAction}>
      {inCart > 0 && <span className={styles.inCart}>{`${boxesText(inCart)} en tu carrito`}</span>}
      {product.soldOut ? (
        single && holds && <span className={styles.allYours}>{ALL_YOURS}</span>
      ) : single ? (
        <Button
          variant="secondary"
          full
          aria-label={`+ caja de ${product.name}`}
          onClick={() => void add({ presentationId: product.mainPresentationId ?? null, slug: product.slug, boxes: 1 })}
        >
          + caja
        </Button>
      ) : (
        <Link to={`/producto/${product.slug}`} className={styles.choose} aria-label={`Escoger presentación de ${product.name}`}>
          Escoger presentación
        </Link>
      )}
    </div>
  );
}
