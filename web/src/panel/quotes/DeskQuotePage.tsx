import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { Link, useBlocker, useLocation, useNavigate, useParams } from "react-router";

import { api, problemOf } from "../../api/api";
import { Dialog, dialogActions } from "../../components/Dialog";
import { Alert, Button, ProblemAlert } from "../../components/ui";
import { usePageMeta } from "../../layout/usePageMeta";
import { branchText, deadlineText, formatMoment, formatPesos, taxOf, type Quote } from "../../quotes/queries";
import { QuoteChat } from "../../quotes/QuoteChat";
import { QuoteLines, SavedTotals, Totals } from "../../quotes/QuoteParts";
import { orderKeys } from "../../quotes/orders";
import { useLiveQuote } from "../../quotes/useLiveQuote";
import { useSession } from "../../session/SessionProvider";
import { canTakeQuotes } from "../access";
import { CancelInactive } from "./CancelInactive";
import type { DeskState, TakenState } from "./DeskPage";
import { DeskOrder } from "./DeskOrder";
import { parsePesos, priceError } from "./prices";
import { boxesAndProducts, CANCEL_REASONS, conflictText, DESK_STATUS, deskKeys, deskQuoteQuery, mineQuery, store } from "./queries";
import styles from "./Desk.module.css";

const LIST = "/panel/cotizaciones";

/**
 * Una cotización en el panel (12-ux-ui/quote-pricing.md, P2 y P3). Antes de tomarla ya muestra el cliente, la sucursal y
 * los productos. Quien la tomó le pone precios o la devuelve a pendientes; los demás solo la ven. Ya pedido, muestra el
 * pedido (12-ux-ui/quote-confirm.md, C4), que cambia solo cuando se paga. Quien la tomó conversa con el cliente al lado
 * (12-ux-ui/quote-chat.md, C3), y la cancela si no le responde (12-ux-ui/quote-advisor-cancel.md).
 */
export function DeskQuotePage() {
  const { quoteId = "" } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { session } = useSession();
  const takes = session.status === "authenticated" && canTakeQuotes(session.me);
  const quote = useQuery(deskQuoteQuery(quoteId));
  const mine = useQuery({ ...mineQuery(), enabled: takes });
  const [justTaken, setJustTaken] = useState(() => (location.state as TakenState | null)?.taken === true);
  const [notice, setNotice] = useState<string | null>(null);
  const [failed, setFailed] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const status = useRef<HTMLSpanElement>(null);
  usePageMeta({ title: quote.data?.quote.quoteNumber ?? "Cotización", noindex: true });

  const data = quote.data?.quote;
  const takenByMe = takes && data?.advisorName != null && (justTaken || (mine.data?.items.some((q) => q.quoteId === quoteId) ?? false));
  const orderId = data?.orderId ?? null;
  useLiveQuote(
    quoteId,
    orderId ? [deskKeys.one(quoteId), orderKeys.one(orderId)] : [deskKeys.one(quoteId)],
    takenByMe && (data?.status === "in_review" || data?.status === "priced" || data?.status === "ordered"),
  );

  if (quote.error) {
    const problem = problemOf(quote.error);
    return (
      <div className={styles.page}>
        {problem.status === 404 ? (
          <>
            <h1>No encontramos esa cotización</h1>
            <p>
              No existe o es de otra agencia. <Link to={LIST}>Ver las cotizaciones</Link>
            </p>
          </>
        ) : (
          <ProblemAlert problem={problem} />
        )}
      </div>
    );
  }
  if (!data || !quote.data) return <p className={styles.page}>Cargando…</p>;

  const act = async (action: "take" | "release") => {
    setBusy(true);
    setNotice(null);
    setFailed(null);
    const {
      data: done,
      error,
      response,
    } = await api.quotes
      .POST(action === "take" ? "/quotes/{quoteId}/take" : "/quotes/{quoteId}/release", { params: { path: { quoteId } } })
      .catch((reason: unknown) => ({ data: undefined, error: reason, response: undefined }));
    setBusy(false);
    if (done && response) {
      store(queryClient, done, response);
      if (action === "take") setJustTaken(true);
      else void navigate(LIST, { state: { notice: `Devolviste ${done.quoteNumber} a pendientes.` } satisfies DeskState });
      return;
    }
    void queryClient.invalidateQueries({ queryKey: deskKeys.all });
    const text = conflictText(error);
    if (text) setNotice(text);
    else setFailed(error);
  };

  const pricing = takenByMe && data.status === "in_review";
  const cancelled = cancelText(data, takenByMe);

  return (
    <div className={takenByMe ? `${styles.page} ${styles.withChat}` : styles.page}>
      <div className={styles.main}>
        <p>
          <Link to={LIST}>Volver a cotizaciones</Link>
        </p>
        <div className={styles.head}>
          <h1>{data.quoteNumber}</h1>
          <span ref={status} tabIndex={-1} className={styles.status}>
            {pricing ? "Tomada por ti" : statusText(data, takenByMe)}
          </span>
        </div>
        <p className={styles.meta}>
          {`${data.customerName ?? ""} · ${boxesAndProducts(data)}`}
          <br />
          {`Para: ${branchText(data)} · enviada el ${formatMoment(data.requestedAt)}`}
          {data.pricedAt && (
            <>
              <br />
              {`Cotizada el ${formatMoment(data.pricedAt)}`}
            </>
          )}
        </p>
        {notice && <Alert tone="info">{notice}</Alert>}
        {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
        {pricing && data.reviewExpiresAt && <p className={styles.deadline}>{`Ponle precios antes ${before(data.reviewExpiresAt)} o se cancela.`}</p>}
        {data.status === "priced" && data.offerExpiresAt && <p className={styles.deadline}>{`El cliente tiene hasta ${deadlineText(data.offerExpiresAt)}`}</p>}
        {cancelled && <p className={styles.deadline}>{cancelled}</p>}
        {data.status === "returned_to_cart" && <p className={styles.deadline}>El cliente la devolvió a su carrito para ajustar las cantidades.</p>}
        {pricing ? (
          <PricingForm
            quote={data}
            etag={quote.data.etag}
            focusFirst={justTaken}
            onReleased={() => void act("release")}
            busy={busy}
            onPriced={() => setTimeout(() => status.current?.focus())}
            onClosed={(text) => {
              setNotice(text);
              void queryClient.invalidateQueries({ queryKey: deskKeys.one(quoteId) });
            }}
          />
        ) : (
          <>
            {orderId && <DeskOrder orderId={orderId} mine={takenByMe} />}
            <QuoteLines quote={data} references />
            <SavedTotals quote={data} />
            {takes && data.status === "in_review" && !data.advisorName && (
              <Button onClick={() => void act("take")} disabled={busy} aria-label={`Tomar ${data.quoteNumber}`}>
                {busy ? "Tomando…" : "Tomar"}
              </Button>
            )}
          </>
        )}
      </div>
      {takenByMe && (
        <div className={styles.side}>
          <QuoteChat
            quoteId={quoteId}
            role="advisor"
            title="Chat con el cliente"
            open={data.status === "in_review" || data.status === "priced"}
            closedText="Esta cotización terminó."
          />
          {(data.status === "in_review" || data.status === "priced") && (
            <CancelInactive quote={data} onCancelled={() => setTimeout(() => status.current?.focus())} onClosed={setNotice} />
          )}
        </div>
      )}
    </div>
  );
}

/** "antes de las 3:20 p. m." o "antes del 16 dic 2026, 7:45 a. m.". */
const before = (value: string) => {
  const text = deadlineText(value);
  return text.startsWith("el ") ? `del ${text.slice(3)}` : `de ${text}`;
};

/** Por qué se canceló sola (12-ux-ui/quote-deadlines.md). */
const EXPIRED: Partial<Record<NonNullable<Quote["cancelReason"]>, string>> = {
  review_expired: "Venció sin precios.",
  customer_no_response: "Venció sin respuesta del cliente.",
};

/** Por qué se canceló: sola, o quién y con qué motivo si fue el asesor (12-ux-ui/quote-advisor-cancel.md, V2). */
function cancelText(quote: Quote, takenByMe: boolean): string | undefined {
  if (!quote.cancelReason) return undefined;
  const reason = CANCEL_REASONS.find(({ value }) => value === quote.cancelReason);
  if (!reason) return EXPIRED[quote.cancelReason];
  return `${takenByMe ? "La cancelaste" : "La canceló el asesor"}: ${reason.label.charAt(0).toLowerCase()}${reason.label.slice(1)}.`;
}

function statusText(quote: Quote, takenByMe: boolean): string {
  if (quote.status === "in_review" && quote.advisorName) return takenByMe ? "Tomada por ti" : `Tomada por ${quote.advisorName}`;
  return DESK_STATUS[quote.status];
}

interface PricingProps {
  quote: Quote;
  etag: string;
  focusFirst: boolean;
  busy: boolean;
  onReleased: () => void;
  onPriced: () => void;
  onClosed: (text: string) => void;
}

/**
 * El precio por caja de cada renglón, en pesos enteros y sin IVA. Calcula mientras escribe, pero el servidor guarda su
 * propio cálculo. Los precios no se guardan a medias: si sale con precios escritos, pregunta antes.
 */
function PricingForm({ quote, etag, focusFirst, busy, onReleased, onPriced, onClosed }: PricingProps) {
  const queryClient = useQueryClient();
  const [prices, setPrices] = useState<Record<number, string>>({});
  const [invalid, setInvalid] = useState<{ itemId: number; text: string } | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [sending, setSending] = useState(false);
  const [failed, setFailed] = useState<unknown>(null);
  const inputs = useRef(new Map<number, HTMLInputElement>());
  const leaving = useRef(false);
  const rate = quote.taxRate ?? "19.00";
  const dirty = Object.values(prices).some((text) => text.trim() !== "");
  const blocker = useBlocker(() => dirty && !leaving.current);

  useEffect(() => {
    if (focusFirst) inputs.current.get(quote.items[0]!.quoteItemId)?.focus();
  }, [focusFirst, quote.items]);

  const parsed = quote.items.map((item) => ({ item, result: parsePesos(prices[item.quoteItemId] ?? "") }));
  const lineOf = (itemId: number) => {
    const found = parsed.find(({ item }) => item.quoteItemId === itemId)!;
    return "pesos" in found.result ? found.result.pesos * found.item.boxes : null;
  };
  const subtotal = parsed.reduce((sum, { item }) => sum + (lineOf(item.quoteItemId) ?? 0), 0);
  const tax = taxOf(subtotal, rate);

  const review = () => {
    setFailed(null);
    for (const { item, result } of parsed) {
      if (!("pesos" in result)) {
        setInvalid({ itemId: item.quoteItemId, text: priceError(result.error, item.description) });
        inputs.current.get(item.quoteItemId)?.focus();
        return;
      }
    }
    setInvalid(null);
    setConfirming(true);
  };

  const send = async () => {
    setSending(true);
    const items = parsed.map(({ item, result }) => ({ quoteItemId: item.quoteItemId, pricePerBox: `${"pesos" in result ? result.pesos : 0}.00` }));
    const { data, error, response } = await api.quotes
      .POST("/quotes/{quoteId}/price", { params: { path: { quoteId: quote.quoteId }, header: { "If-Match": etag } }, body: { items } })
      .catch((reason: unknown) => ({ data: undefined, error: reason, response: undefined }));
    setSending(false);
    setConfirming(false);
    if (data && response) {
      leaving.current = true;
      store(queryClient, data, response);
      onPriced();
      return;
    }
    const text = conflictText(error);
    if (text) {
      leaving.current = true;
      onClosed(text);
      return;
    }
    const problem = problemOf(error);
    // Cambió mientras escribía: se vuelve a pedir y lo escrito se queda
    if (problem.status === 412) void queryClient.invalidateQueries({ queryKey: deskKeys.one(quote.quoteId) });
    setFailed(error);
  };

  return (
    <>
      <QuoteLines
        quote={quote}
        references
        price={(item) => {
          const line = lineOf(item.quoteItemId);
          const wrong = invalid?.itemId === item.quoteItemId;
          return (
            <span className={styles.priceCell}>
              <span className={styles.priceInput}>
                {`${item.boxes === 1 ? "1 caja" : `${item.boxes} cajas`} × $`}
                <input
                  ref={(element) => {
                    if (element) inputs.current.set(item.quoteItemId, element);
                    else inputs.current.delete(item.quoteItemId);
                  }}
                  type="text"
                  inputMode="numeric"
                  autoComplete="off"
                  aria-label={`Precio por caja de ${item.description}`}
                  aria-invalid={wrong || undefined}
                  aria-describedby={wrong ? "price-error" : undefined}
                  value={prices[item.quoteItemId] ?? ""}
                  onChange={(event) => setPrices((current) => ({ ...current, [item.quoteItemId]: event.target.value }))}
                />
                por caja
              </span>
              <strong data-testid={`line-${item.quoteItemId}`}>{line === null ? "—" : formatPesos(line)}</strong>
            </span>
          );
        }}
      />
      {invalid && (
        <p id="price-error" className={styles.error}>
          {invalid.text}
        </p>
      )}
      <Totals subtotal={subtotal} tax={tax} total={subtotal + tax} rate={rate} />
      {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
      <div className={styles.actions}>
        <Button onClick={review} disabled={sending || busy}>
          Enviar cotización
        </Button>
        <Button
          variant="ghost"
          disabled={sending || busy}
          onClick={() => {
            leaving.current = true;
            onReleased();
          }}
        >
          Devolver a pendientes
        </Button>
      </div>
      {confirming && (
        <Dialog title="Enviar la cotización" onClose={() => setConfirming(false)}>
          <p>{`¿Enviar la cotización a ${quote.customerName ?? "el cliente"} por ${formatPesos(subtotal + tax)}? El cliente la verá enseguida y ya no podrás cambiar los precios.`}</p>
          <div className={dialogActions}>
            <Button variant="ghost" onClick={() => setConfirming(false)}>
              Seguir revisando
            </Button>
            <Button onClick={() => void send()} disabled={sending}>
              {sending ? "Enviando…" : "Enviar cotización"}
            </Button>
          </div>
        </Dialog>
      )}
      {blocker.state === "blocked" && (
        <Dialog title="¿Salir sin enviar la cotización?" onClose={() => blocker.reset()}>
          <p>Los precios que escribiste no se guardan hasta que envíes la cotización.</p>
          <div className={dialogActions}>
            <Button variant="ghost" onClick={() => blocker.reset()}>
              Seguir escribiendo
            </Button>
            <Button onClick={() => blocker.proceed()}>Salir</Button>
          </div>
        </Dialog>
      )}
    </>
  );
}
