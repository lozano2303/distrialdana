import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router";

import { problemOf } from "../api/api";
import { PlaceholderImage, productPath } from "../catalog/CatalogParts";
import { Dialog, dialogActions } from "../components/Dialog";
import { Alert, Button, ProblemAlert } from "../components/ui";
import { useMyRegistration } from "../customers/queries";
import { usePageMeta } from "../layout/usePageMeta";
import type { ReturnedState } from "../quotes/QuotePage";
import { BlockedPanel } from "./Blocked";
import { BoxStepper, parseBoxes } from "./BoxStepper";
import { BranchLine } from "./Branch";
import styles from "./Cart.module.css";
import { useCart } from "./CartProvider";
import { accessOf, adjustmentText, boxesText, type CartItem, type CartState } from "./queries";
import { useLiveStock } from "./useLiveStock";

const LAST_MINUTE = 60;

/**
 * HU-QUO-001: el carrito del cliente, con las cajas apartadas 5 minutos (12-ux-ui/cart.md, C3 y C4). Al vencer, los
 * productos siguen aquí sin cajas apartadas. Sin precios: los pone el asesor en la cotización. Al llegar de ajustar una
 * cotización, lo anuncia y el foco va al título (12-ux-ui/quote-adjust.md, A1).
 */
export function CartPage() {
  const { state, error, adjustments, clear } = useCart();
  const registration = useMyRegistration();
  const title = useRef<HTMLHeadingElement>(null);
  const [clearing, setClearing] = useState(false);
  const location = useLocation();
  const [returned] = useState(() => (location.state as ReturnedState | null)?.returnedQuote ?? null);
  usePageMeta({ title: "Carrito", noindex: true });
  useEffect(() => {
    if (returned) title.current?.focus();
  }, [returned]);

  const items = state?.cart.items ?? [];
  const counted = items.filter((item) => item.status === "reserved" || item.status === "not_reserved").length;
  const { blocked } = registration.data === undefined ? {} : accessOf(registration.data);

  return (
    <div className={styles.page}>
      <h1 ref={title} tabIndex={-1}>
        Carrito
      </h1>
      {returned && <Alert tone="success">{`Los productos de ${returned} volvieron a tu carrito. Cambia las cajas y envíala de nuevo.`}</Alert>}
      {error !== null && <ProblemAlert problem={problemOf(error)} />}
      {!state && error === null && <p>Cargando…</p>}
      {state && (
        <>
          <BranchLine />
          {items.length === 0 && blocked && <BlockedPanel blocked={blocked} registration={registration.data ?? null} />}
          {items.length === 0 && !blocked && (
            <p>
              Tu carrito está vacío. <Link to="/catalogo">Explora el catálogo</Link> o revisa <Link to="/cotizaciones">Mis cotizaciones</Link>
            </p>
          )}
          {items.length > 0 && <Reservation state={state} onReserved={() => title.current?.focus()} />}
          {adjustments.length > 0 && items.length > 0 && (
            <Alert tone="info" title="Ajustamos tu carrito">
              <ul className={styles.adjustments}>
                {adjustments.map((adjustment) => (
                  <li key={adjustment.presentationId}>{adjustmentText(adjustment)}</li>
                ))}
              </ul>
            </Alert>
          )}
          <Items items={items} onEmpty={() => title.current?.focus()} />
          {items.length > 0 && (
            <>
              <p className={styles.total} aria-live="polite">
                {`${boxesText(state.cart.totalBoxes)} · ${counted === 1 ? "1 producto" : `${counted} productos`}`}
              </p>
              <p className={styles.hint}>Cada cambio vuelve a reservar 5 minutos.</p>
              <Submit state={state} blocked={blocked !== undefined} />
              <Button variant="ghost" className={styles.flush} onClick={() => setClearing(true)}>
                Vaciar carrito
              </Button>
            </>
          )}
        </>
      )}
      {clearing && (
        <Dialog title="¿Vaciar el carrito?" onClose={() => setClearing(false)}>
          <p>Se quitan todos los productos y se liberan sus cajas.</p>
          <div className={dialogActions}>
            <Button
              onClick={async () => {
                setClearing(false);
                if (await clear()) title.current?.focus();
              }}
            >
              Sí, vaciar
            </Button>
            <Button variant="ghost" onClick={() => setClearing(false)}>
              Cancelar
            </Button>
          </div>
        </Dialog>
      )}
    </div>
  );
}

/** Por qué no puede enviar aunque lo intente (12-ux-ui/quote-request.md, S1). Null si puede. */
function whyNotSubmit(state: CartState, blocked: boolean) {
  const { cart } = state;
  if (blocked || (cart.branch && !cart.branch.canReserve)) return <>No puedes enviar la solicitud desde esta sucursal.</>;
  if (cart.submitBlockedBy === "open_quotes_limit") {
    return (
      <>
        Ya tienes 2 cotizaciones abiertas. Cuando una termine, puedes enviar otra. <Link to="/cotizaciones">Ver mis cotizaciones</Link>
      </>
    );
  }
  if (cart.submitBlockedBy === "daily_cancellations_limit") {
    return <>Hoy llegaste al límite de cancelaciones. Mañana puedes enviar otra solicitud. Si es urgente, escríbele a tu asesor.</>;
  }
  if (cart.items.some((item) => item.status === "sold_out" || item.status === "unavailable")) return <>Quita los productos sin cajas para enviar tu solicitud.</>;
  return null;
}

/**
 * HU-QUO-002: enviar lo que está viendo. No pide otra confirmación: todo está a la vista y se puede cancelar. Si no
 * puede, el botón sigue enfocable y el lector dice la razón.
 */
function Submit({ state, blocked }: { state: CartState; blocked: boolean }) {
  const { submit } = useCart();
  const navigate = useNavigate();
  const [sending, setSending] = useState(false);
  const reason = whyNotSubmit(state, blocked);
  const id = "submit-reason";
  const send = async () => {
    if (reason || sending) return;
    setSending(true);
    const sent = await submit();
    setSending(false);
    if (sent) void navigate(sent.to, { state: sent.quote ? { sent: true } : undefined });
  };
  return (
    <div className={styles.submit}>
      <Button full onClick={send} aria-disabled={reason !== null || sending} aria-describedby={reason ? id : undefined}>
        {sending ? "Enviando…" : "Solicitar cotización"}
      </Button>
      {reason ? (
        <p id={id} className={styles.submitReason}>
          {reason}
        </p>
      ) : (
        <p className={styles.hint}>Tu asesor te responde con los precios. Todavía no es un pedido.</p>
      )}
    </div>
  );
}

/** Los segundos que le quedan a la reserva. Se miran cada segundo; un carrito recién llegado cuenta desde que llegó. */
function useSecondsLeft({ expiresAt, receivedAt }: CartState): number {
  const [now, setNow] = useState(receivedAt);
  useEffect(() => {
    if (expiresAt === null) return;
    const tick = () => setNow(Date.now());
    const first = setTimeout(tick);
    const timer = setInterval(tick, 1000);
    return () => {
      clearTimeout(first);
      clearInterval(timer);
    };
  }, [expiresAt]);
  return expiresAt === null ? 0 : Math.max(0, Math.ceil((expiresAt - Math.max(now, receivedAt)) / 1000));
}

const clock = (seconds: number) => `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;

/**
 * El contador de la reserva, o qué pasó con ella. El contador no se lee cada segundo: aparte se anuncia al quedar un
 * minuto y al vencer.
 */
function Reservation({ state, onReserved }: { state: CartState; onReserved: () => void }) {
  const { reserve } = useCart();
  const [reserving, setReserving] = useState(false);
  const { cart } = state;
  const seconds = useSecondsLeft(state);
  const counting = seconds > 0;
  // Vencida en esta página aunque el servidor no haya respondido todavía, por ejemplo sin conexión
  const released = !counting && cart.items.some((item) => item.status === "not_reserved" || item.status === "reserved");
  const back = counting && cart.items.some((item) => item.status === "not_reserved");

  const again = async () => {
    setReserving(true);
    const done = await reserve();
    setReserving(false);
    // El botón desaparece
    if (done) onReserved();
  };
  const button = (
    <Button onClick={again} disabled={reserving}>
      {reserving ? "Reservando…" : "Volver a reservar"}
    </Button>
  );

  return (
    <>
      <p className="visually-hidden" aria-live="polite">
        {counting && seconds <= LAST_MINUTE && "Queda menos de 1 minuto de la reserva."}
        {released && "La reserva venció y liberamos las cajas."}
      </p>
      {counting && (
        <div role="timer" className={`${styles.timer} ${seconds <= LAST_MINUTE ? styles.timerLast : ""}`}>
          <TimerIcon />
          {seconds <= LAST_MINUTE ? (
            <span>
              La reserva vence en <strong>{clock(seconds)}</strong>. Cualquier cambio la renueva
            </span>
          ) : (
            <span>
              Tus cajas están reservadas por <strong>{clock(seconds)}</strong>
            </span>
          )}
        </div>
      )}
      {cart.branch && !cart.branch.canReserve ? (
        <p className={styles.released}>Esta sucursal no puede pedir por ahora. Escoge otra o escríbele a tu asesor.</p>
      ) : (
        <>
          {released && (
            <div className={styles.released}>
              <p>Pasaron 5 minutos sin cambios y liberamos las cajas. Tus productos siguen aquí.</p>
              {button}
            </div>
          )}
          {back && (
            <div className={styles.released}>
              <p>Volvió a haber cajas de un producto que no tenías apartado.</p>
              {button}
            </div>
          )}
        </>
      )}
    </>
  );
}

function TimerIcon() {
  return (
    <svg width={20} height={20} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" aria-hidden="true">
      <circle cx="12" cy="13" r="8" />
      <path d="M12 9v4l2.5 1.5M9 2h6" />
    </svg>
  );
}

/** Al quitar un producto, el foco pasa al siguiente (o al último que quede); sin ninguno, al título. */
function Items({ items, onEmpty }: { items: CartItem[]; onEmpty: () => void }) {
  const { remove } = useCart();
  const list = useRef<HTMLUListElement>(null);
  const focusAt = useRef<number | null>(null);
  useEffect(() => {
    if (focusAt.current === null) return;
    const buttons = list.current?.querySelectorAll<HTMLElement>("[data-remove]") ?? [];
    const next = buttons[Math.min(focusAt.current, buttons.length - 1)];
    focusAt.current = null;
    if (next) next.focus();
    else onEmpty();
  }, [items, onEmpty]);

  if (items.length === 0) return null;
  return (
    <ul ref={list} aria-label="Productos del carrito" className={styles.items}>
      {items.map((item, index) => (
        <CartRow
          key={item.presentationId}
          item={item}
          onRemove={async () => {
            focusAt.current = index;
            if (!(await remove(item.presentationId, item.productName))) focusAt.current = null;
          }}
        />
      ))}
    </ul>
  );
}

const STATUS: Partial<Record<CartItem["status"], string>> = { sold_out: "Sin cajas disponibles", unavailable: "Ya no está disponible" };

function CartRow({ item, onRemove }: { item: CartItem; onRemove: () => Promise<void> }) {
  const id = `cart-item-${item.presentationId}`;
  const { text, step, type, done } = useBoxesDraft(item);
  const [removing, setRemoving] = useState(false);
  const status = STATUS[item.status];
  const { state, refresh } = useCart();
  // Lo apartado no se escucha: nadie se lo puede quitar. Lo demás, por si vuelve a haber o si otro se lo lleva
  const loose = item.status === "sold_out" || item.status === "not_reserved";
  useLiveStock(loose ? state?.cart.branch?.agencyId : undefined, item.presentationId, (boxes) => {
    if ((boxes === 0) !== (item.status === "sold_out")) refresh();
  });
  return (
    <li aria-labelledby={id} className={styles.item}>
      <span className={styles.itemImage}>{item.imageUrl ? <img src={item.imageUrl} alt="" loading="lazy" /> : <PlaceholderImage />}</span>
      <div className={styles.itemMain}>
        {item.status === "unavailable" ? (
          <span id={id} className={styles.itemName}>
            {item.productName}
          </span>
        ) : (
          <Link id={id} to={productPath(item.productSlug, item.presentationId)} className={styles.itemName}>
            {item.productName}
          </Link>
        )}
        <span className={styles.itemPack}>
          {item.shortName} · Caja × {item.unitsPerBox}
        </span>
        {status && <span className={styles.itemStatus}>{status}</span>}
      </div>
      <div className={styles.itemActions}>
        {!status && <BoxStepper name={item.productName} text={text} onStep={step} onType={type} onDone={done} />}
        <Button
          variant="ghost"
          data-remove
          aria-label={`Quitar ${item.productName}`}
          disabled={removing}
          onClick={async () => {
            setRemoving(true);
            await onRemove();
            setRemoving(false);
          }}
        >
          Quitar
        </Button>
      </div>
    </li>
  );
}

/** Lo que espera a que la persona deje de tocar los botones, para mandar un solo cambio. */
const SETTLE = 500;

/**
 * Las cajas que está poniendo antes de guardarlas: los botones esperan medio segundo y lo escrito, a Enter o a salir
 * del campo. Si sale de la página antes, se guarda igual. Si no es un número entero mayor que
 * cero, o el servidor lo rechaza, dice por qué y vuelve a lo que tenía.
 */
function useBoxesDraft(item: CartItem) {
  const { setBoxes, rejectBoxes } = useCart();
  const [draft, setDraft] = useState<string | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const pending = useRef<string | null>(null);
  const latest = useRef({ item, setBoxes, rejectBoxes });
  useEffect(() => {
    latest.current = { item, setBoxes, rejectBoxes };
  });

  const save = useCallback(async () => {
    clearTimeout(timer.current);
    const text = pending.current;
    if (text === null) return;
    pending.current = null;
    const boxes = parseBoxes(text);
    const { item: current, setBoxes: send, rejectBoxes: reject } = latest.current;
    if (boxes === null) reject();
    else if (boxes !== current.boxes) await send(current.presentationId, boxes);
    // Si siguió cambiando mientras se guardaba, manda lo último
    if (pending.current === null) setDraft(null);
  }, []);
  useEffect(() => () => void save(), [save]);

  const write = (text: string) => {
    clearTimeout(timer.current);
    pending.current = text;
    setDraft(text);
  };
  return {
    text: draft ?? String(item.boxes),
    type: write,
    step: (boxes: number) => {
      write(String(boxes));
      timer.current = setTimeout(() => void save(), SETTLE);
    },
    done: () => void save(),
  };
}
