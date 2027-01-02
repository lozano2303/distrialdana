import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useId, useRef, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router";

import { api, problemOf } from "../api/api";
import { useCart } from "../cart/CartProvider";
import { boxesText, cartQuery, cartState } from "../cart/queries";
import { catalogKeys } from "../catalog/queries";
import { Dialog, dialogActions } from "../components/Dialog";
import { Alert, Button, checkClass, ProblemAlert } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";
import { useSession } from "../session/SessionProvider";
import { branchText, formatMoment, isOpen, quoteKeys, quoteQuery, STATUS_TEXT, type Quote } from "./queries";
import { ConfirmOrder } from "./ConfirmOrder";
import { QuoteChat } from "./QuoteChat";
import { QuoteLines, SavedTotals } from "./QuoteParts";
import { useLiveQuote } from "./useLiveQuote";
import styles from "./Quotes.module.css";

/** Lo que llega al abrir el detalle justo después de enviarla. */
export interface SentState {
  sent: true;
}

/** Lo que llega al carrito justo después de ajustar una cotización: su número. */
export interface ReturnedState {
  returnedQuote: string;
}

/**
 * El detalle de una cotización (12-ux-ui/quote-request.md, S2) y cancelarla (HU-QUO-006, S3). Los productos quedan
 * como se pidieron. Cuando la toman dice quién la revisa, y con precios muestra los renglones y los totales
 * (12-ux-ui/quote-pricing.md, P4); cambia sola mientras está abierta. Cotizada, se confirma como pedido
 * (12-ux-ui/quote-confirm.md, C1); ya pedido, enlaza al recibo. Abierta, dice hasta cuándo, y vencida, por qué se
 * canceló (12-ux-ui/quote-deadlines.md, Q1). Abierta, también se ajusta: vuelve al carrito (12-ux-ui/quote-adjust.md, A1).
 * Al lado, el chat con el asesor, con atajos a lo mismo (12-ux-ui/quote-chat.md, C2).
 * La ruta usa el identificador; una ajena o que no existe se ve igual.
 */
export function QuotePage() {
  const { quoteId = "" } = useParams();
  const location = useLocation();
  const quote = useQuery(quoteQuery(quoteId));
  const [sent] = useState(() => (location.state as SentState | null)?.sent === true);
  const [cancelling, setCancelling] = useState(false);
  const [adjusting, setAdjusting] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [closed, setClosed] = useState<string | null>(null);
  const received = useRef<HTMLDivElement>(null);
  const status = useRef<HTMLSpanElement>(null);
  const focusStatus = useRef(false);
  usePageMeta({ title: quote.data?.quoteNumber ?? "Cotización", noindex: true });

  const data = quote.data;
  useLiveQuote(quoteId, [quoteKeys.one(quoteId), quoteKeys.all], data !== undefined && isOpen(data.status));
  // Al enviarla, el foco pasa al mensaje de recibido; al cancelarla, al nuevo estado
  useEffect(() => {
    if (sent && data) received.current?.focus();
  }, [sent, data]);
  useEffect(() => {
    if (focusStatus.current && data && !cancelling && !adjusting) {
      focusStatus.current = false;
      status.current?.focus();
    }
  }, [data, cancelling, adjusting]);

  if (quote.error) {
    const problem = problemOf(quote.error);
    return (
      <div className={styles.page}>
        {problem.status === 404 ? (
          <>
            <h1>No encontramos esa cotización</h1>
            <p>
              No existe o no es de tu cuenta. <Link to="/cotizaciones">Ver mis cotizaciones</Link>
            </p>
          </>
        ) : (
          <ProblemAlert problem={problem} />
        )}
      </div>
    );
  }
  if (!data) return <p className={styles.page}>Cargando…</p>;

  const chatOpen = data.status === "priced" || (data.status === "in_review" && data.advisorName != null);

  return (
    <div className={`${styles.page} ${styles.withChat}`}>
      <div className={styles.top}>
        {sent && (
          <div ref={received} tabIndex={-1} className={styles.received}>
            <Alert tone="success">{`Recibimos tu solicitud ${data.quoteNumber}. Tu asesor te responde en horario hábil.`}</Alert>
          </div>
        )}
        <div className={styles.head}>
          <h1>{data.quoteNumber}</h1>
          <span ref={status} tabIndex={-1} className={`${styles.status} ${styles[data.status]}`}>
            {STATUS_TEXT[data.status]}
          </span>
        </div>
        {data.advisorName && data.status === "in_review" && <p className={styles.advisor}>{`${data.advisorName} está revisando tu solicitud.`}</p>}
        {data.advisorName && data.pricedAt && <p className={styles.advisor}>{`Te atiende ${data.advisorName} · cotizada el ${formatMoment(data.pricedAt)}`}</p>}
        <p className={styles.meta}>
          Enviada el {formatMoment(data.requestedAt)}
          <br />
          Para: {branchText(data)}
          {data.cancelledAt && (
            <>
              <br />
              Cancelada el {formatMoment(data.cancelledAt)}
            </>
          )}
          {data.returnedAt && (
            <>
              <br />
              La devolviste a tu carrito el {formatMoment(data.returnedAt)}
            </>
          )}
        </p>
        <p role="status" className={styles.hint}>
          {data.cancelReason ? (EXPIRED_TEXT[data.cancelReason] ?? "") : ""}
        </p>
        {closed && <Alert tone="info">{closed}</Alert>}
      </div>
      <div className={styles.side}>
        <QuoteChat
          quoteId={data.quoteId}
          role="customer"
          title="Chat con tu asesor"
          open={chatOpen}
          waiting={data.status === "in_review" && data.advisorName == null}
          closedText="Esta cotización terminó. Si necesitas algo, escríbele a tu asesor por WhatsApp."
          quickActions={
            chatOpen && !confirming
              ? {
                  onConfirm: data.status === "priced" ? () => setConfirming(true) : undefined,
                  onAdjust: () => setAdjusting(true),
                  onCancel: () => setCancelling(true),
                }
              : undefined
          }
        />
      </div>
      <div className={styles.main}>
        {data.orderId && data.orderNumber && (
          <p className={styles.orderLink}>
            <Link to={`/pedidos/${data.orderId}`}>{`Ver el pedido ${data.orderNumber}`}</Link>
          </p>
        )}
        <QuoteLines quote={data} />
        <SavedTotals quote={data} />
        <p className={styles.total}>{`${boxesText(data.totalBoxes)} · ${data.items.length === 1 ? "1 producto" : `${data.items.length} productos`}`}</p>
        {confirming && data.status === "priced" ? (
          <ConfirmOrder
            quote={data}
            onClosed={(reason) => {
              setConfirming(false);
              if (reason) {
                setClosed(reason);
                focusStatus.current = true;
              }
            }}
          />
        ) : (
          isOpen(data.status) && (
            <div className={styles.actions}>
              {data.status === "in_review" && <p className={styles.hint}>Tus cajas están apartadas mientras te respondemos.</p>}
              {data.status === "in_review" && data.reviewExpiresAt && (
                <p className={styles.hint}>
                  {`Un asesor la revisa en horario laboral. Si no alcanzamos a responderte antes del ${formatMoment(data.reviewExpiresAt)}, se cancela y te avisamos.`}
                </p>
              )}
              {data.status === "priced" && data.offerExpiresAt && (
                <p className={styles.hint}>{`Confírmala antes del ${formatMoment(data.offerExpiresAt)}. Después se cancela y tus cajas quedan libres.`}</p>
              )}
              {data.status === "priced" && <Button onClick={() => setConfirming(true)}>Confirmar como pedido</Button>}
              <Button variant="secondary" onClick={() => setAdjusting(true)}>
                Ajustar cantidades
              </Button>
              <Button variant="secondary" onClick={() => setCancelling(true)}>
                Cancelar solicitud
              </Button>
            </div>
          )
        )}
        <p>
          <Link to="/cotizaciones">Ver mis cotizaciones</Link>
        </p>
      </div>
      {adjusting && (
        <AdjustDialog
          quote={data}
          onClose={() => setAdjusting(false)}
          onClosed={(reason) => {
            setClosed(reason);
            focusStatus.current = true;
            setAdjusting(false);
          }}
        />
      )}
      {cancelling && (
        <CancelDialog
          quote={data}
          onClose={() => setCancelling(false)}
          onDone={(problem) => {
            setClosed(problem);
            focusStatus.current = true;
            setCancelling(false);
          }}
        />
      )}
    </div>
  );
}

/**
 * Por qué se canceló sola (12-ux-ui/quote-deadlines.md, Q1) o por el asesor (12-ux-ui/quote-advisor-cancel.md, V3). La que
 * canceló el cliente ya dice cuándo.
 */
const EXPIRED_TEXT: Partial<Record<NonNullable<Quote["cancelReason"]>, string>> = {
  review_expired: "Se canceló porque no alcanzamos a atenderla a tiempo. Tus cajas quedaron libres; puedes volver a pedirla.",
  customer_inactive: "Tu asesor la canceló porque no recibió respuesta. Tus cajas quedaron libres; puedes volver a pedirla.",
  customer_no_response: "Se canceló porque no la confirmaste a tiempo. Tus cajas quedaron libres.",
};

/**
 * Devuelve la cotización al carrito para cambiar las cajas (12-ux-ui/quote-adjust.md, A1). Solo con el carrito vacío:
 * si tiene productos, no pregunta. Empieza en "Volver".
 */
function AdjustDialog({ quote, onClose, onClosed }: { quote: Quote; onClose: () => void; onClosed: (closed: string) => void }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const { state } = useCart();
  const { session } = useSession();
  const [full, setFull] = useState(false);
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState<unknown>(null);
  const backId = useId();
  useEffect(() => document.getElementById(backId)?.focus(), [backId, full]);
  const userId = session.status === "authenticated" ? session.me.userId : null;
  const blocked = full || (state?.cart.items.length ?? 0) > 0;

  const adjust = async () => {
    setSaving(true);
    setFailed(null);
    const { data, error, response } = await api.quotes
      .POST("/quotes/{quoteId}/return-to-cart", { params: { path: { quoteId: quote.quoteId } } })
      .catch((reason: unknown) => ({ data: undefined, error: reason, response: undefined }));
    setSaving(false);
    void queryClient.invalidateQueries({ queryKey: quoteKeys.all });
    if (data && response && userId) {
      // El carrito ya viene lleno en la respuesta: se muestra sin pedirlo otra vez
      queryClient.setQueryData(cartQuery(userId).queryKey, cartState(data, response));
      const returned: ReturnedState = { returnedQuote: quote.quoteNumber };
      return navigate("/carrito", { state: returned });
    }
    const problem = problemOf(error);
    if (problem.code === "quote_closed") return onClosed(problem.detail ?? problem.title);
    if (problem.code === "cart_not_empty") {
      if (userId) void queryClient.invalidateQueries({ queryKey: cartQuery(userId).queryKey });
      return setFull(true);
    }
    setFailed(error);
  };

  return (
    <Dialog title="¿Ajustar las cantidades?" onClose={onClose}>
      {blocked ? (
        <>
          <p>Tu carrito tiene productos. Envíalo o vacíalo para ajustar esta cotización.</p>
          <p>
            <Link to="/carrito">Ver mi carrito</Link>
          </p>
          <div className={dialogActions}>
            <Button id={backId} variant="ghost" onClick={onClose}>
              Volver
            </Button>
          </div>
        </>
      ) : (
        <>
          <p>Esta solicitud se cierra y sus productos vuelven a tu carrito, con las cajas apartadas por 5 minutos. Para seguir, la envías de nuevo.</p>
          {quote.status === "priced" && <Alert tone="info">Los precios de esta cotización se pierden: el asesor la cotiza de nuevo.</Alert>}
          {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
          <div className={dialogActions}>
            <Button id={backId} variant="ghost" onClick={onClose}>
              Volver
            </Button>
            <Button onClick={adjust} disabled={saving}>
              {saving ? "Ajustando…" : "Ajustar"}
            </Button>
          </div>
        </>
      )}
    </Dialog>
  );
}

const MOTIVES = [
  { value: "wrong_order", label: "Me equivoqué en el pedido" },
  { value: "not_needed", label: "Ya no lo necesito" },
  { value: "slow_response", label: "Se demoró la respuesta" },
  { value: "other", label: "Otro motivo" },
] as const;

type Motive = (typeof MOTIVES)[number]["value"];

/** Pide confirmar y dice que las cajas se liberan; el motivo es opcional. Empieza en "Volver". */
function CancelDialog({ quote, onClose, onDone }: { quote: Quote; onClose: () => void; onDone: (closed: string | null) => void }) {
  const queryClient = useQueryClient();
  const { state } = useCart();
  const { session } = useSession();
  const [motive, setMotive] = useState<Motive | null>(null);
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState<unknown>(null);
  const backId = useId();
  useEffect(() => document.getElementById(backId)?.focus(), [backId]);
  const last = state?.cart.cancellationsLeftToday === 1;

  const cancel = async () => {
    setSaving(true);
    setFailed(null);
    const { data, error } = await api.quotes
      .POST("/quotes/{quoteId}/cancel", { params: { path: { quoteId: quote.quoteId } }, body: motive ? { motive } : {} })
      .catch((reason: unknown) => ({ data: undefined, error: reason }));
    setSaving(false);
    // Cambian el límite del carrito, las cajas disponibles y la lista
    void queryClient.invalidateQueries({ queryKey: quoteKeys.all });
    if (session.status === "authenticated") void queryClient.invalidateQueries({ queryKey: cartQuery(session.me.userId).queryKey });
    void queryClient.invalidateQueries({ queryKey: catalogKeys.productPages });
    if (data) {
      queryClient.setQueryData(quoteKeys.one(quote.quoteId), data);
      return onDone(null);
    }
    const problem = problemOf(error);
    // Ya terminó: se muestra en qué quedó
    if (problem.code === "quote_closed") return onDone(problem.detail ?? problem.title);
    setFailed(error);
  };

  return (
    <Dialog title={`¿Cancelar la solicitud ${quote.quoteNumber}?`} onClose={onClose}>
      <p>{`Vamos a liberar tus ${boxesText(quote.totalBoxes)} y otros clientes podrán pedirlas. No se puede deshacer.`}</p>
      {last && <Alert tone="info">Es tu última cancelación de hoy. Podrás enviar otra solicitud mañana.</Alert>}
      {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
      <fieldset className={styles.motives}>
        <legend>¿Por qué la cancelas? (opcional)</legend>
        {MOTIVES.map((option) => (
          <label key={option.value} className={checkClass}>
            <input type="radio" name="motive" checked={motive === option.value} onChange={() => setMotive(option.value)} />
            {option.label}
          </label>
        ))}
      </fieldset>
      <div className={dialogActions}>
        <Button id={backId} variant="ghost" onClick={onClose}>
          Volver
        </Button>
        <Button onClick={cancel} disabled={saving}>
          {saving ? "Cancelando…" : "Cancelar solicitud"}
        </Button>
      </div>
    </Dialog>
  );
}
