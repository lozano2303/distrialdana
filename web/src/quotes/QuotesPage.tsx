import { useQuery } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router";

import { problemOf } from "../api/api";
import { boxesText } from "../cart/queries";
import { ProblemAlert } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";
import { branchText, formatDay, formatPesos, myQuotesQuery, STATUS_TEXT } from "./queries";
import styles from "./Quotes.module.css";

/**
 * HU-QUO-007: Mis cotizaciones, la más nueva primero y de a 20 (12-ux-ui/quote-request.md, S2). Son las de todas sus
 * sucursales, y cada una dice cuál. En revisión no hay total: dice que espera al asesor; con precios, el total.
 */
export function QuotesPage() {
  usePageMeta({ title: "Mis cotizaciones", noindex: true });
  const [params] = useSearchParams();
  const page = Math.max(0, Number(params.get("pagina") ?? 1) - 1) || 0;
  const quotes = useQuery(myQuotesQuery(page));
  const data = quotes.data;

  return (
    <div className={styles.page}>
      <h1>Mis cotizaciones</h1>
      {quotes.error && <ProblemAlert problem={problemOf(quotes.error)} />}
      {quotes.isPending && <p>Cargando…</p>}
      {data && data.items.length === 0 && page === 0 && (
        <p>
          Todavía no has pedido cotizaciones. Arma tu carrito y envíalo desde el <Link to="/catalogo">catálogo</Link>.
        </p>
      )}
      {data && data.items.length > 0 && (
        <ul aria-label="Tus cotizaciones" className={styles.list}>
          {data.items.map((quote) => (
            <li key={quote.quoteId} className={styles.row}>
              <span className={styles.rowTop}>
                <Link to={`/cotizaciones/${quote.quoteId}`} className={styles.number}>
                  {quote.quoteNumber}
                </Link>
                <span>{formatDay(quote.requestedAt)}</span>
                <span className={`${styles.status} ${styles[quote.status]}`}>{STATUS_TEXT[quote.status]}</span>
                {quote.totalAmount && <strong className={styles.rowTotal}>{formatPesos(quote.totalAmount)}</strong>}
              </span>
              {quote.orderId && quote.orderNumber && (
                <span className={styles.rowDetail}>
                  Pedido <Link to={`/pedidos/${quote.orderId}`}>{quote.orderNumber}</Link>
                </span>
              )}
              <span className={styles.rowDetail}>{`${boxesText(quote.totalBoxes)} · ${branchText(quote)}`}</span>
            </li>
          ))}
        </ul>
      )}
      {data && data.page.totalPages > 1 && (
        <nav aria-label="Páginas" className={styles.pages}>
          {page > 0 && <Link to={page === 1 ? "/cotizaciones" : `/cotizaciones?pagina=${page}`}>Anteriores</Link>}
          <span>
            Página {page + 1} de {data.page.totalPages}
          </span>
          {page + 1 < data.page.totalPages && <Link to={`/cotizaciones?pagina=${page + 2}`}>Siguientes</Link>}
        </nav>
      )}
    </div>
  );
}
