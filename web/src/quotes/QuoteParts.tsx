import type { ReactNode } from "react";

import { boxesText } from "../cart/queries";
import { formatPesos, percentText, type Quote } from "./queries";
import styles from "./Quotes.module.css";

/**
 * Los productos como se pidieron y, si ya tienen precio, cajas × precio y el total del renglón.
 *
 * @param price lo que va a la derecha de cada renglón, en vez del precio guardado: el campo del asesor
 * @param references con la referencia, que el asesor usa para buscar el precio
 */
export function QuoteLines({ quote, price, references = false }: { quote: Quote; price?: (item: Quote["items"][number]) => ReactNode; references?: boolean }) {
  return (
    <ul aria-label="Productos de la cotización" className={styles.items}>
      {quote.items.map((item) => (
        <li key={item.quoteItemId} className={price ? `${styles.item} ${styles.editing}` : styles.item}>
          <span>
            <span className={styles.itemName}>{item.description}</span>
            <span className={styles.itemPack}>{references ? `Caja × ${item.unitsPerBox} · Ref. ${item.reference}` : `Caja × ${item.unitsPerBox}`}</span>
          </span>
          {price ? (
            price(item)
          ) : item.pricePerBox && item.lineTotal ? (
            <span className={styles.itemPrice}>
              <span>{`${item.boxes} × ${formatPesos(item.pricePerBox)}`}</span>
              <strong>{formatPesos(item.lineTotal)}</strong>
            </span>
          ) : (
            <span className={styles.itemBoxes}>{boxesText(item.boxes)}</span>
          )}
        </li>
      ))}
    </ul>
  );
}

/** Subtotal, IVA con su porcentaje y total. Se anuncia al cambiar, sin interrumpir. */
export function Totals({ subtotal, tax, total, rate }: { subtotal: number; tax: number; total: number; rate: string }) {
  return (
    <section aria-label="Totales" className={styles.totals}>
      <dl aria-live="polite">
        <div>
          <dt>Subtotal</dt>
          <dd>{formatPesos(subtotal)}</dd>
        </div>
        <div>
          <dt>{`IVA ${percentText(rate)} %`}</dt>
          <dd>{formatPesos(tax)}</dd>
        </div>
        <div className={styles.grandTotal}>
          <dt>Total</dt>
          <dd>{formatPesos(total)}</dd>
        </div>
      </dl>
    </section>
  );
}

/** Los totales que ya guardó el servidor. */
export function SavedTotals({ quote }: { quote: Quote }) {
  if (!quote.subtotalAmount || !quote.taxAmount || !quote.totalAmount || !quote.taxRate) return null;
  return <Totals subtotal={Number(quote.subtotalAmount)} tax={Number(quote.taxAmount)} total={Number(quote.totalAmount)} rate={quote.taxRate} />;
}
