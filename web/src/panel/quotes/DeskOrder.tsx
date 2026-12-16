import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { api, problemOf } from "../../api/api";
import { Button, ProblemAlert } from "../../components/ui";
import { orderKeys, orderQuery, townOf, type Order } from "../../quotes/orders";
import { formatMoment } from "../../quotes/queries";
import styles from "./Desk.module.css";

/**
 * El pedido de la cotización, como lo ve el asesor (12-ux-ui/quote-confirm.md, C4): cómo se paga, dónde se entrega y,
 * si es otra dirección, confirmarla. Con esto lo digita en el ERP (Q-073).
 *
 * @param mine si la cotizó él: solo él confirma la dirección
 */
export function DeskOrder({ orderId, mine }: { orderId: string; mine: boolean }) {
  const queryClient = useQueryClient();
  const order = useQuery(orderQuery(orderId));
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState<unknown>(null);
  const data = order.data;

  if (order.error) return <ProblemAlert problem={problemOf(order.error)} />;
  if (!data) return <p>Cargando el pedido…</p>;

  const confirmAddress = async () => {
    setSaving(true);
    setFailed(null);
    const { data: done, error } = await api.quotes
      .POST("/orders/{orderId}/delivery-address/confirm", { params: { path: { orderId } } })
      .catch((reason: unknown) => ({ data: undefined, error: reason }));
    setSaving(false);
    if (done) queryClient.setQueryData(orderKeys.one(orderId), done);
    else setFailed(error);
  };

  const unpaid = data.paymentMethod === "bank_transfer" && data.payment.state !== "paid";
  return (
    <section aria-label={`Pedido ${data.orderNumber}`} className={styles.order}>
      <p className={styles.orderTitle}>{`Pedido ${data.orderNumber} · confirmado el ${formatMoment(data.createdAt)}`}</p>
      <dl>
        <div>
          <dt>Pago</dt>
          <dd>
            {paymentLine(data)}
            {unpaid && <span className={styles.orderNote}>No se despacha hasta que se apruebe el pago.</span>}
          </dd>
        </div>
        <div>
          <dt>Entrega</dt>
          <dd>
            {data.deliveryType === "other_address"
              ? `Otra dirección: ${data.deliveryAddress ?? ""} · ${townOf(data.deliveryMunicipalityName)}`
              : `Dirección registrada: ${data.branch.address} · ${townOf(data.branch.municipalityName)}`}
            {data.deliveryNote && <span className={styles.orderNote}>{`Nota: ${data.deliveryNote}`}</span>}
            {data.deliveryType === "other_address" &&
              (data.deliveryConfirmed ? (
                <span className={styles.orderNote}>{data.deliveryConfirmedAt ? `Dirección confirmada el ${formatMoment(data.deliveryConfirmedAt)}` : "Dirección confirmada"}</span>
              ) : (
                <span className={styles.orderNote}>Sin confirmar: habla con el cliente antes de despachar.</span>
              ))}
          </dd>
        </div>
      </dl>
      {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
      {mine && data.deliveryType === "other_address" && !data.deliveryConfirmed && (
        <Button onClick={confirmAddress} disabled={saving}>
          {saving ? "Confirmando…" : "Confirmar dirección"}
        </Button>
      )}
    </section>
  );
}

function paymentLine({ paymentMethod, payment }: Order): string {
  if (paymentMethod === "cash_on_delivery") return "Contra entrega";
  return payment.state === "paid" && payment.paidAt ? `Transferencia · pagado el ${formatMoment(payment.paidAt)}` : "Transferencia · pendiente de pago";
}
