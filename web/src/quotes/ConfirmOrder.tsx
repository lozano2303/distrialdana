import type { Problem } from "@distrialdana/api-client";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { useNavigate } from "react-router";

import { api, problemOf } from "../api/api";
import { coverageQuery } from "../api/coverage";
import { Alert, Button, checkClass, ProblemAlert, SelectField, TextAreaField, TextField } from "../components/ui";
import { blankPaymentWindow, startPayment, type Order } from "./orders";
import { formatPesos, quoteKeys, STATUS_TEXT, type Quote, type QuoteStatus } from "./queries";
import styles from "./Quotes.module.css";

type Payment = Order["paymentMethod"];

/** Lo que llega al recibo justo después de confirmar. */
export interface ConfirmedState {
  /** La página de pago, si el navegador no dejó abrir la ventana. */
  paymentUrl?: string;
}

/**
 * Confirmar la cotización cotizada como pedido (12-ux-ui/quote-confirm.md, C1): cómo paga y dónde lo recibe. Con
 * transferencia, al confirmar se abre la página de pago de la pasarela.
 *
 * @param onClosed sin pedido: volvió a la cotización o ya no estaba cotizada (con el porqué)
 */
export function ConfirmOrder({ quote, onClosed }: { quote: Quote; onClosed: (reason: string | null) => void }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const towns = useQuery({
    ...coverageQuery,
    select: (agencies) => agencies.find((agency) => agency.agencyId === quote.agencyId)?.municipalities ?? [],
  });
  const [payment, setPayment] = useState<Payment | null>(null);
  const [other, setOther] = useState<boolean | null>(null);
  const [address, setAddress] = useState("");
  const [town, setTown] = useState("");
  const [note, setNote] = useState("");
  const [missing, setMissing] = useState<string | null>(null);
  const [failed, setFailed] = useState<Problem | null>(null);
  const [saving, setSaving] = useState(false);
  const title = useRef<HTMLHeadingElement>(null);
  const firstPayment = useRef<HTMLInputElement>(null);
  const firstDelivery = useRef<HTMLInputElement>(null);
  const addressField = useRef<HTMLInputElement>(null);
  const townField = useRef<HTMLSelectElement>(null);
  useEffect(() => title.current?.focus(), []);

  /** Lo primero que falta, con su campo. */
  const check = (): [string, HTMLElement | null] | null => {
    if (!payment) return ["Escoge cómo pagas.", firstPayment.current];
    if (other === null) return ["Escoge dónde lo recibes.", firstDelivery.current];
    if (other && !address.trim()) return ["Escribe la dirección de entrega.", addressField.current];
    if (other && !town) return ["Escoge el municipio.", townField.current];
    return null;
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const problem = check();
    setMissing(problem?.[0] ?? null);
    if (problem) return problem[1]?.focus();
    // Dentro del clic, para que el navegador no la bloquee
    const popup = payment === "bank_transfer" ? blankPaymentWindow() : null;
    setSaving(true);
    setFailed(null);
    const body = other
      ? { paymentMethod: payment!, deliveryType: "other_address" as const, deliveryAddress: address.trim(), deliveryMunicipalityId: Number(town), ...(note.trim() ? { deliveryNote: note.trim() } : {}) }
      : { paymentMethod: payment!, deliveryType: "registered_address" as const };
    const { data, error } = await api.quotes
      .POST("/quotes/{quoteId}/confirm", { params: { path: { quoteId: quote.quoteId } }, body })
      .catch((reason: unknown) => ({ data: undefined, error: reason }));
    void queryClient.invalidateQueries({ queryKey: quoteKeys.all });
    if (!data) {
      popup?.close();
      setSaving(false);
      const problem = problemOf(error);
      const status = (problem as Problem & { quoteStatus?: QuoteStatus }).quoteStatus;
      if (problem.code === "quote_not_priced" && status) {
        return onClosed(`Esta cotización ya no se puede confirmar: quedó ${STATUS_TEXT[status]}.`);
      }
      return setFailed(problem);
    }
    const state: ConfirmedState = {};
    if (data.paymentMethod === "bank_transfer") {
      // El pedido ya existe: si la pasarela falla, se paga desde el recibo
      const url = await startPayment(data.orderId).catch(() => null);
      if (url && popup) popup.location.href = url;
      else popup?.close();
      if (url && !popup) state.paymentUrl = url;
    }
    navigate(`/pedidos/${data.orderId}`, { state });
  };

  const transfer = payment === "bank_transfer";
  return (
    <form aria-label={`Confirmar ${quote.quoteNumber}`} className={styles.confirm} onSubmit={submit} noValidate>
      <div className={styles.confirmHead}>
        <h2 ref={title} tabIndex={-1}>{`Confirmar ${quote.quoteNumber}`}</h2>
        <strong>{`Total ${formatPesos(quote.totalAmount ?? 0)}`}</strong>
      </div>
      {missing && (
        <div role="alert" className={styles.missing}>
          {missing}
        </div>
      )}
      <ProblemAlert problem={failed} />
      <fieldset className={styles.choices}>
        <legend>¿Cómo pagas?</legend>
        <label className={checkClass}>
          <input ref={firstPayment} type="radio" name="payment" checked={payment === "cash_on_delivery"} onChange={() => setPayment("cash_on_delivery")} />
          Contra entrega: pagas cuando recibes
        </label>
        <label className={checkClass}>
          <input type="radio" name="payment" checked={transfer} onChange={() => setPayment("bank_transfer")} />
          Transferencia: pagas ahora por PSE
        </label>
        {transfer && <p className={styles.hint}>Se abre la página de pago de tu banco en otra ventana.</p>}
      </fieldset>
      <fieldset className={styles.choices}>
        <legend>¿Dónde lo recibes?</legend>
        <label className={checkClass}>
          <input ref={firstDelivery} type="radio" name="delivery" checked={other === false} onChange={() => setOther(false)} />
          {`${quote.branch.address} · ${quote.branch.municipalityName.split(",")[0]} (tu sucursal)`}
        </label>
        <label className={checkClass}>
          <input type="radio" name="delivery" checked={other === true} onChange={() => setOther(true)} />
          En otra dirección
        </label>
        {other && (
          <div className={styles.otherAddress}>
            <TextField ref={addressField} label="Dirección" value={address} maxLength={200} autoComplete="street-address" onChange={(e) => setAddress(e.target.value)} />
            <SelectField ref={townField} label="Municipio" value={town} onChange={(e) => setTown(e.target.value)}>
              <option value="">Escoge el municipio</option>
              {(towns.data ?? []).map((municipality) => (
                <option key={municipality.municipalityId} value={municipality.municipalityId}>
                  {municipality.name}
                </option>
              ))}
            </SelectField>
            <TextAreaField label="Nota para la entrega (opcional)" value={note} maxLength={250} rows={2} onChange={(e) => setNote(e.target.value)} />
            <p className={styles.hint}>Tu asesor confirma esta dirección antes de despachar.</p>
          </div>
        )}
      </fieldset>
      {towns.error && <Alert tone="info">No pudimos cargar los municipios. Puedes recibirlo en tu sucursal o intentarlo otra vez.</Alert>}
      <div className={styles.confirmActions}>
        <Button type="submit" disabled={saving}>
          {saving ? "Confirmando…" : transfer ? "Confirmar y pagar" : "Confirmar pedido"}
        </Button>
        <Button variant="ghost" onClick={() => onClosed(null)}>
          Volver a la cotización
        </Button>
      </div>
    </form>
  );
}
