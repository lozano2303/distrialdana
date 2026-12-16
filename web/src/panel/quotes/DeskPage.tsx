import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router";

import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert } from "../../components/ui";
import { usePageMeta } from "../../layout/usePageMeta";
import { live } from "../../notifications/liveTopics";
import { branchText, deadlineText, formatHour, formatMoment, formatPesos, isDueSoon, isToday, type QuoteSummary } from "../../quotes/queries";
import { useSession } from "../../session/SessionProvider";
import { canTakeQuotes } from "../access";
import { boxesAndProducts, conflictText, DESK_STATUS, deskKeys, listQuery, store, type View } from "./queries";
import styles from "./Desk.module.css";

/** Lo que llega a la lista desde el detalle, por ejemplo al devolverla a pendientes. */
export interface DeskState {
  notice?: string;
}

/** Lo que llega al detalle justo después de tomarla desde la lista. */
export interface TakenState {
  taken: true;
}

/** La cola personal de las pendientes (07-api/realtime.md). */
export const REQUESTS = "/user/queue/quote-requests";

/**
 * Cotizaciones del panel (12-ux-ui/quote-pricing.md, P1): las pendientes de su agencia, la más vieja primero, y las que
 * tomó. Las pendientes se actualizan solas. El administrador solo ve las pendientes y no las toma.
 */
export function DeskPage() {
  usePageMeta({ title: "Cotizaciones", noindex: true });
  const now = useNow();
  const { session } = useSession();
  const location = useLocation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [params, setParams] = useSearchParams();
  const takes = session.status === "authenticated" && canTakeQuotes(session.me);
  const view: View = takes && params.get("vista") === "mias" ? "mine" : "pending";
  const pending = useQuery(listQuery("pending"));
  const mine = useQuery({ ...listQuery("mine"), enabled: takes });
  const [notice, setNotice] = useState(() => (location.state as DeskState | null)?.notice ?? null);
  const [conflict, setConflict] = useState<string | null>(null);
  const [failed, setFailed] = useState<unknown>(null);
  const [changed, setChanged] = useState("");
  const [taking, setTaking] = useState<string | null>(null);

  // Llega una nueva, la tomó otro, la devolvieron o la cancelaron: se vuelve a pedir y se anuncia sin mover el foco
  useEffect(() => {
    const refresh = () => {
      void queryClient.invalidateQueries({ queryKey: ["quotes", "desk", "list"] });
      setChanged("Las pendientes cambiaron.");
    };
    return live.listen(REQUESTS, refresh, refresh);
  }, [queryClient]);

  const take = async (quote: QuoteSummary) => {
    setTaking(quote.quoteId);
    setNotice(null);
    setConflict(null);
    setFailed(null);
    const { data, error, response } = await api.quotes
      .POST("/quotes/{quoteId}/take", { params: { path: { quoteId: quote.quoteId } } })
      .catch((reason: unknown) => ({ data: undefined, error: reason, response: undefined }));
    setTaking(null);
    if (data && response) {
      store(queryClient, data, response);
      void navigate(`/panel/cotizaciones/${data.quoteId}`, { state: { taken: true } satisfies TakenState });
      return;
    }
    void queryClient.invalidateQueries({ queryKey: deskKeys.all });
    const text = conflictText(error);
    if (text) setConflict(text);
    else setFailed(error);
  };

  const data = view === "pending" ? pending : mine;
  const items = data.data?.items ?? [];
  const tab = (value: View, label: string) => (
    <button
      type="button"
      role="tab"
      aria-selected={view === value}
      className={styles.tab}
      onClick={() => setParams(value === "mine" ? { vista: "mias" } : {}, { replace: true })}
    >
      {label}
    </button>
  );

  return (
    <div className={styles.page}>
      <h1>Cotizaciones</h1>
      {notice && <Alert tone="success">{notice}</Alert>}
      {conflict && <Alert tone="info">{conflict}</Alert>}
      {failed !== null && <ProblemAlert problem={problemOf(failed)} />}
      <div role="tablist" aria-label="Qué cotizaciones ver" className={styles.tabs}>
        {tab("pending", pending.data ? `Pendientes (${pending.data.page.totalElements})` : "Pendientes")}
        {takes && tab("mine", mine.data ? `Mías (${mine.data.page.totalElements})` : "Mías")}
      </div>
      <p role="status" className={styles.announce}>
        {changed}
      </p>
      {data.error && <ProblemAlert problem={problemOf(data.error)} />}
      {data.isPending && <p>Cargando…</p>}
      {data.data && items.length === 0 && (
        <p className={styles.empty}>{view === "pending" ? "No hay solicitudes pendientes." : "No has tomado solicitudes."}</p>
      )}
      {items.length > 0 && (
        <ul aria-label={view === "pending" ? "Solicitudes pendientes" : "Mis solicitudes"} className={styles.list}>
          {items.map((quote) => (
            <li key={quote.quoteId} className={styles.row}>
              <span className={styles.rowMain}>
                <span className={styles.rowTop}>
                  <Link to={`/panel/cotizaciones/${quote.quoteId}`} className={styles.number}>
                    {quote.quoteNumber}
                  </Link>
                  {` · ${quote.customerName ?? ""} · ${boxesAndProducts(quote)}`}
                </span>
                <span className={styles.rowDetail}>
                  {`${branchText(quote)} · ${waited(quote.requestedAt)}`}
                  <Due quote={quote} now={now} />
                </span>
              </span>
              {view === "mine" && (
                <span className={styles.rowSide}>
                  <span className={styles.status}>{DESK_STATUS[quote.status]}</span>
                  {quote.totalAmount && <strong>{formatPesos(quote.totalAmount)}</strong>}
                </span>
              )}
              {view === "pending" && takes && (
                <Button onClick={() => void take(quote)} disabled={taking !== null} aria-label={`Tomar ${quote.quoteNumber}`}>
                  {taking === quote.quoteId ? "Tomando…" : "Tomar"}
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/**
 * Cuándo vence (12-ux-ui/quote-deadlines.md, Q2): en revisión, el plazo del asesor, resaltado y con "vence pronto"
 * faltando 30 minutos o menos; cotizada, hasta cuándo tiene el cliente.
 */
function Due({ quote, now }: { quote: QuoteSummary; now: number }) {
  if (quote.status === "in_review" && quote.reviewExpiresAt) {
    const at = quote.reviewExpiresAt;
    const when = isToday(at, now) ? formatHour(at) : formatMoment(at);
    return isDueSoon(at, now) ? (
      <>
        {" · "}
        <strong className={styles.soon}>{`vence pronto, ${when}`}</strong>
      </>
    ) : (
      ` · vence ${when}`
    );
  }
  if (quote.status === "priced" && quote.offerExpiresAt) return ` · el cliente tiene hasta ${deadlineText(quote.offerExpiresAt, now)}`;
  return null;
}

/** La hora del equipo, al minuto: para que "vence pronto" aparezca sin recargar. */
function useNow(): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(timer);
  }, []);
  return now;
}

const relative = new Intl.RelativeTimeFormat("es-CO", { numeric: "auto" });

/** "hace 12 min", "hace 3 horas", "hace 2 días": cuánto lleva esperando. */
export function waited(requestedAt: string, now = Date.now()): string {
  const minutes = Math.max(0, Math.round((now - new Date(requestedAt).getTime()) / 60_000));
  if (minutes < 60) return minutes === 0 ? "ahora" : `hace ${minutes} min`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return relative.format(-hours, "hour");
  return relative.format(-Math.round(hours / 24), "day");
}
