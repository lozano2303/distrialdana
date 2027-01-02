import { useInfiniteQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useId, useRef, useState } from "react";

import { api, problemOf } from "../../api/api";
import { Dialog, dialogActions } from "../../components/Dialog";
import { Alert, Button, checkClass, ProblemAlert, TextAreaField } from "../../components/ui";
import { deadlineText, type Quote } from "../../quotes/queries";
import { chatKey, chatQuery, type Message } from "../../quotes/QuoteChat";
import { CANCEL_REASONS, conflictText, deskKeys, store, type CancelReason } from "./queries";
import styles from "./Desk.module.css";

const WAIT = 15 * 60_000;

/**
 * Desde cuándo puede cancelarla, en milisegundos: 15 minutos después del primer mensaje del asesor que el cliente no ha
 * contestado, desde que la tomó. Null si no hay. El servidor decide; esto es para mostrarlo.
 *
 * @param messages del más nuevo al más viejo
 */
function cancellableAt(messages: Message[], takenAt: string): number | null {
  let asked: string | null = null;
  for (const message of messages) {
    if (message.senderType === "customer" || Date.parse(message.createdAt) < Date.parse(takenAt)) break;
    if (message.senderType === "advisor") asked = message.createdAt;
  }
  return asked === null ? null : Date.parse(asked) + WAIT;
}

/** Si ya llegó esa hora. Cambia sola al cumplirse, sin recargar. */
function useReached(at: number | null): boolean {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (at === null) return;
    const timer = setTimeout(() => setNow(Date.now()), Math.max(0, at - Date.now()));
    return () => clearTimeout(timer);
  }, [at, now]);
  return at !== null && now >= at;
}

interface Props {
  quote: Quote;
  onCancelled: () => void;
  /** Terminó en el camino: dice en qué quedó. */
  onClosed: (text: string) => void;
}

/**
 * Debajo del chat, para quien la tomó: desde cuándo puede cancelarla si el cliente no responde, y el botón al cumplirse
 * los 15 minutos (HU-QUO-014, 12-ux-ui/quote-advisor-cancel.md, V1 y V2).
 */
export function CancelInactive({ quote, onCancelled, onClosed }: Props) {
  const queryClient = useQueryClient();
  const { data } = useInfiniteQuery(chatQuery(quote.quoteId));
  const messages = data?.pages.flatMap((page) => page.items) ?? [];
  const at = quote.takenAt ? cancellableAt(messages, quote.takenAt) : null;
  const reached = useReached(at);
  const [cancelling, setCancelling] = useState(false);
  // Por qué no se canceló. Deja de mostrarse cuando el asesor vuelve a escribir
  const [notice, setNotice] = useState<{ text: string; after?: string } | null>(null);
  const lastMine = messages.find((message) => message.senderType === "advisor")?.messageId;
  if (!data) return null;

  let text = "Si el cliente deja de responder, escríbele. Podrás cancelarla 15 minutos después.";
  // La hora ya termina en punto ("a. m."): la frase no lleva otro
  if (reached) text = "El cliente no ha respondido en 15 minutos.";
  else if (at !== null) text = `Si el cliente no responde, podrás cancelarla desde ${deadlineText(new Date(at).toISOString())}`;

  return (
    <div className={styles.inactive}>
      {notice && notice.after === lastMine && <Alert tone="info">{notice.text}</Alert>}
      <p role="status">{text}</p>
      {reached && (
        <Button
          variant="secondary"
          onClick={() => {
            setNotice(null);
            setCancelling(true);
          }}
        >
          Cancelar cotización
        </Button>
      )}
      {cancelling && (
        <CancelDialog
          quote={quote}
          onClose={() => setCancelling(false)}
          onDone={() => {
            setCancelling(false);
            onCancelled();
          }}
          onClosed={(reason) => {
            setCancelling(false);
            onClosed(reason);
          }}
          onRefused={(reason) => {
            setCancelling(false);
            setNotice({ text: reason, after: lastMine });
            void queryClient.invalidateQueries({ queryKey: chatKey(quote.quoteId) });
          }}
        />
      )}
    </div>
  );
}

interface DialogProps {
  quote: Quote;
  onClose: () => void;
  onDone: () => void;
  onClosed: (text: string) => void;
  /** El cliente respondió, o todavía puede responder. */
  onRefused: (text: string) => void;
}

/** Pide el motivo, que es obligatorio. Empieza en "Volver". */
function CancelDialog({ quote, onClose, onDone, onClosed, onRefused }: DialogProps) {
  const queryClient = useQueryClient();
  const [reason, setReason] = useState<CancelReason | null>(null);
  const [note, setNote] = useState("");
  const [missing, setMissing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [failed, setFailed] = useState<unknown>(null);
  const first = useRef<HTMLInputElement>(null);
  const backId = useId();
  const errorId = useId();
  useEffect(() => document.getElementById(backId)?.focus(), [backId]);

  const cancel = async () => {
    if (!reason) {
      setMissing(true);
      first.current?.focus();
      return;
    }
    setSaving(true);
    setFailed(null);
    const seen = reason === "possible_false_order" ? note.trim() : "";
    const { data, error, response } = await api.quotes
      .POST("/quotes/{quoteId}/cancel", { params: { path: { quoteId: quote.quoteId } }, body: seen ? { reason, note: seen } : { reason } })
      .catch((cause: unknown) => ({ data: undefined, error: cause, response: undefined }));
    setSaving(false);
    if (data && response) {
      store(queryClient, data, response);
      // El mensaje del sistema, por si no alcanzó a llegar en vivo
      void queryClient.invalidateQueries({ queryKey: chatKey(quote.quoteId) });
      return onDone();
    }
    const problem = problemOf(error) as ReturnType<typeof problemOf> & { cancellableAt?: string };
    if (problem.code === "customer_not_asked") return onRefused("El cliente respondió. Revisa el chat.");
    if (problem.code === "customer_not_inactive" && problem.cancellableAt) {
      return onRefused(`El cliente todavía puede responder. Podrás cancelarla desde ${deadlineText(problem.cancellableAt)}`);
    }
    const closed = conflictText(error);
    if (closed) {
      void queryClient.invalidateQueries({ queryKey: deskKeys.all });
      return onClosed(closed);
    }
    setFailed(error);
  };

  return (
    <Dialog title={`¿Cancelar ${quote.quoteNumber}?`} onClose={onClose}>
      <p>Las cajas quedan libres y le avisamos al cliente. No se puede deshacer.</p>
      {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
      <fieldset
        role="radiogroup"
        aria-required="true"
        aria-invalid={missing || undefined}
        aria-describedby={missing ? errorId : undefined}
        className={styles.reasons}
      >
        <legend>¿Por qué? (obligatorio)</legend>
        {CANCEL_REASONS.map((option, i) => (
          <label key={option.value} className={checkClass}>
            <input
              ref={i === 0 ? first : undefined}
              type="radio"
              name="reason"
              checked={reason === option.value}
              onChange={() => {
                setReason(option.value);
                setMissing(false);
              }}
            />
            {option.label}
          </label>
        ))}
        {missing && (
          <p id={errorId} role="alert" className={styles.error}>
            Escoge un motivo.
          </p>
        )}
      </fieldset>
      {reason === "possible_false_order" && (
        <>
          <Alert tone="info">Suma al contador de abuso del cliente. El cliente no ve este motivo.</Alert>
          <TextAreaField label="¿Qué viste? (opcional)" value={note} maxLength={250} rows={3} onChange={(event) => setNote(event.target.value)} />
        </>
      )}
      <div className={dialogActions}>
        <Button id={backId} variant="ghost" onClick={onClose}>
          Volver
        </Button>
        <Button onClick={() => void cancel()} disabled={saving}>
          {saving ? "Cancelando…" : "Cancelar cotización"}
        </Button>
      </div>
    </Dialog>
  );
}
