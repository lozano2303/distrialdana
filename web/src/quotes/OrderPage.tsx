import type { Problem } from "@distrialdana/api-client";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useParams } from "react-router";

import { problemOf } from "../api/api";
import { Button, ProblemAlert } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";
import type { ConfirmedState } from "./ConfirmOrder";
import { blankPaymentWindow, deliveryText, orderKeys, orderQuery, payLabel, paymentText, startPayment } from "./orders";
import { formatPesos } from "./queries";
import { useLiveQuote } from "./useLiveQuote";
import styles from "./Quotes.module.css";

/**
 * El recibo del pedido (12-ux-ui/quote-confirm.md, C2) y pagar por transferencia (C3). El estado del pago cambia solo
 * cuando avisa la pasarela. Uno ajeno o que no existe se ve igual.
 */
export function OrderPage() {
  const { orderId = "" } = useParams();
  const location = useLocation();
  const queryClient = useQueryClient();
  const order = useQuery(orderQuery(orderId));
  const [paymentUrl, setPaymentUrl] = useState(() => (location.state as ConfirmedState | null)?.paymentUrl ?? null);
  const [paying, setPaying] = useState(false);
  const [failed, setFailed] = useState<Problem | null>(null);
  const title = useRef<HTMLHeadingElement>(null);
  const data = order.data;
  usePageMeta({ title: data?.orderNumber ?? "Pedido", noindex: true });
  useLiveQuote(data?.quoteId ?? "", [orderKeys.one(orderId)], data !== undefined);
  // Al llegar, el foco va al título
  const loaded = data !== undefined;
  useEffect(() => {
    if (loaded) title.current?.focus();
  }, [loaded]);

  if (order.error) {
    const problem = problemOf(order.error);
    return (
      <div className={styles.page}>
        {problem.status === 404 ? (
          <>
            <h1>No encontramos ese pedido</h1>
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

  const pay = async () => {
    // Dentro del clic, para que el navegador no la bloquee
    const popup = blankPaymentWindow();
    setPaying(true);
    setFailed(null);
    try {
      const url = await startPayment(data.orderId);
      if (popup) popup.location.href = url;
      setPaymentUrl(popup ? null : url);
    } catch (reason) {
      popup?.close();
      setFailed(problemOf(reason));
    } finally {
      setPaying(false);
      void queryClient.invalidateQueries({ queryKey: orderKeys.one(orderId) });
    }
  };

  const label = payLabel(data);
  const unpaid = data.paymentMethod === "bank_transfer" && data.payment.state !== "paid";
  return (
    <div className={styles.page}>
      <h1 ref={title} tabIndex={-1}>{`Pedido ${data.orderNumber} confirmado`}</h1>
      <section aria-label="Tu pedido" className={styles.receipt}>
        <dl>
          <div>
            <dt>Total</dt>
            <dd>{formatPesos(data.totalAmount)}</dd>
          </div>
          <div>
            <dt>Pago</dt>
            <dd role="status" aria-label="Pago">
              {data.paymentMethod === "bank_transfer" && <span className={styles.receiptMethod}>Transferencia</span>}
              {paymentText(data)}
            </dd>
          </div>
          <div>
            <dt>Entrega</dt>
            <dd>
              {deliveryText(data)}
              {data.deliveryNote && <span className={styles.receiptNote}>{`Nota: ${data.deliveryNote}`}</span>}
              {!data.deliveryConfirmed && <span className={styles.receiptNote}>Tu asesor confirma esta dirección antes de despachar.</span>}
            </dd>
          </div>
          <div>
            <dt>Te atiende</dt>
            <dd>{data.advisorName}</dd>
          </div>
        </dl>
      </section>
      <ProblemAlert problem={failed} />
      {label && (
        <div className={styles.payActions}>
          <Button onClick={pay} disabled={paying}>
            {paying ? "Abriendo la página de pago…" : label}
          </Button>
          <span className={styles.hint}>Se abre la página de pago de tu banco en otra ventana.</span>
        </div>
      )}
      {paymentUrl && unpaid && (
        <p>
          <a href={paymentUrl} target="_blank" rel="noopener noreferrer">
            Abrir la página de pago
          </a>
        </p>
      )}
      <p>{unpaid ? `Cuando se apruebe tu pago, ${data.advisorName} alista tu pedido.` : `${data.advisorName} alista tu pedido y te avisa cuando salga.`}</p>
      <p>
        <Link to={`/cotizaciones/${data.quoteId}`}>Ver la cotización</Link>
      </p>
    </div>
  );
}
