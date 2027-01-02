import type { QuotesSchemas } from "@distrialdana/api-client";
import { infiniteQueryOptions, useInfiniteQuery, useQueryClient, type InfiniteData } from "@tanstack/react-query";
import { useCallback, useEffect, useId, useLayoutEffect, useRef, useState, type KeyboardEvent } from "react";

import { api, problemOf } from "../api/api";
import { Alert, Button } from "../components/ui";
import { live } from "../notifications/liveTopics";
import { formatHour } from "./queries";
import styles from "./QuoteChat.module.css";

export type Message = QuotesSchemas["Message"];

interface Page {
  items: Message[];
  nextCursor?: string | null;
}

/** De a cuántos se traen (12-ux-ui/quote-chat.md, C2). */
const PAGE = 30;

const MAX = 2000;

/** Qué tan cerca del final, en píxeles, cuenta como estar leyendo lo último. */
const NEAR_BOTTOM = 80;

/** Desde cuántos caracteres restantes se avisa. */
const NEAR = 200;

/** Las preguntas listas del cliente (por confirmar con comercial). */
export const QUESTIONS = ["¿Tienen otra marca?", "¿Cuándo me llega?", "¿Me pueden dar un mejor precio?"] as const;

export const chatKey = (quoteId: string) => ["quotes", "chat", quoteId] as const;

/** Los mensajes, del más nuevo al más viejo. También los lee la cancelación del asesor, sin pedirlos otra vez. */
export const chatQuery = (quoteId: string) =>
  infiniteQueryOptions({
    queryKey: chatKey(quoteId),
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.quotes.GET("/quotes/{quoteId}/messages", {
        params: { path: { quoteId }, query: { limit: PAGE, ...(pageParam ? { after: pageParam } : {}) } },
      });
      if (!data) throw problemOf(error);
      return data as Page;
    },
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });

/** Los atajos del cliente a lo que ya existe en la página (CA4). Confirmar solo si está cotizada. */
export interface QuickActions {
  onConfirm?: () => void;
  onAdjust: () => void;
  onCancel: () => void;
}

interface Props {
  quoteId: string;
  /** Quién usa la pantalla: sus mensajes son los propios. */
  role: "customer" | "advisor";
  title: string;
  /** Tomada en revisión o cotizada: se puede escribir. */
  open: boolean;
  /** En revisión y sin tomar: todavía no hay con quién hablar. */
  waiting?: boolean;
  /** Lo que dice debajo de la conversación cuando ya terminó. */
  closedText: string;
  quickActions?: QuickActions;
}

interface Pending {
  localId: number;
  body: string;
  quickAction?: "ask";
  failed: boolean;
}

/**
 * El chat de la cotización (HU-QUO-008, 12-ux-ui/quote-chat.md). Los mensajes llegan en vivo por el destino de la
 * cotización; lo de la otra persona se marca leído mientras la página está a la vista. Lo escrito no se pierde si el
 * envío falla: queda con "Reintentar".
 */
export function QuoteChat({ quoteId, role, title, open, waiting = false, closedText, quickActions }: Props) {
  const queryClient = useQueryClient();
  const titleId = useId();
  const countId = useId();
  const [text, setText] = useState("");
  const [pending, setPending] = useState<Pending[]>([]);
  const [closed, setClosed] = useState<string | null>(null);
  const [announced, setAnnounced] = useState("");
  const nextLocal = useRef(1);
  const other = role === "customer" ? "advisor" : "customer";
  const otherName = role === "customer" ? "Tu asesor" : "Cliente";
  const key = chatKey(quoteId);

  const messages = useInfiniteQuery({ ...chatQuery(quoteId), enabled: !waiting });

  /** Del más viejo al más nuevo. */
  const shown = (messages.data?.pages ?? []).flatMap((page) => page.items).toReversed();

  const update = useCallback(
    (change: (items: Message[]) => Message[]) =>
      queryClient.setQueryData<InfiniteData<Page>>(key, (data) =>
        data ? { ...data, pages: data.pages.map((page, i) => (i === 0 ? { ...page, items: change(page.items) } : page)) } : data,
      ),
    // La llave cambia solo con la cotización
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [queryClient, quoteId],
  );

  /** Uno nuevo, una sola vez aunque llegue por la respuesta y por el tiempo real. */
  const add = useCallback(
    (message: Message) => {
      const known = queryClient.getQueryData<InfiniteData<Page>>(key)?.pages.some((page) => page.items.some((m) => m.messageId === message.messageId));
      if (!known) update((items) => [message, ...items]);
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [queryClient, quoteId, update],
  );

  const unread = shown.some((m) => m.senderType === other && !m.readAt);
  const markRead = useCallback(async () => {
    if (document.visibilityState !== "visible") return;
    const { response } = await api.quotes.POST("/quotes/{quoteId}/messages/read", { params: { path: { quoteId } } }).catch(() => ({ response: undefined }));
    if (!response?.ok) return;
    const now = new Date().toISOString();
    update((items) => items.map((m) => (m.senderType === other && !m.readAt ? { ...m, readAt: now } : m)));
  }, [quoteId, other, update]);

  // Al abrir, y al volver a la pestaña, lo de la otra persona queda leído
  useEffect(() => {
    if (unread) void markRead();
  }, [unread, markRead]);
  useEffect(() => {
    const onVisible = () => {
      if (document.visibilityState === "visible" && unread) void markRead();
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, [unread, markRead]);

  useEffect(() => {
    if (!open) return;
    return live.listen<Message & { readerType?: string; readAt?: string }>(
      `/topic/quotes/${quoteId}`,
      (data, type) => {
        if (type === "quote_message_created") {
          add({
            messageId: data.messageId,
            senderType: data.senderType,
            body: data.body,
            quickAction: data.quickAction ?? null,
            readAt: data.readAt ?? null,
            createdAt: data.createdAt,
          });
          if (data.senderType === other) setAnnounced(`${otherName}: ${data.body}`);
        } else if (type === "quote_messages_read" && data.readerType === other && data.readAt) {
          const readAt = data.readAt;
          update((items) => items.map((m) => (m.senderType === role && !m.readAt ? { ...m, readAt } : m)));
        }
      },
      () => void queryClient.invalidateQueries({ queryKey: key }),
    );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, quoteId, other, otherName, role, add, update, queryClient]);

  const send = async (body: string, quickAction?: "ask", retrying?: number) => {
    const localId = retrying ?? nextLocal.current++;
    setPending((list) =>
      retrying ? list.map((p) => (p.localId === localId ? { ...p, failed: false } : p)) : [...list, { localId, body, quickAction, failed: false }],
    );
    const { data, error } = await api.quotes
      .POST("/quotes/{quoteId}/messages", { params: { path: { quoteId } }, body: quickAction ? { body, quickAction } : { body } })
      .catch((reason: unknown) => ({ data: undefined, error: reason }));
    if (data) {
      add(data);
      return setPending((list) => list.filter((p) => p.localId !== localId));
    }
    const problem = problemOf(error);
    if (problem.code === "chat_closed") {
      setClosed(problem.detail ?? problem.title);
      void queryClient.invalidateQueries({ queryKey: ["quotes"] });
      return setPending((list) => list.filter((p) => p.localId !== localId));
    }
    setPending((list) => list.map((p) => (p.localId === localId ? { ...p, failed: true } : p)));
  };

  const submit = () => {
    const body = text.trim();
    if (!body) return;
    setText("");
    void send(body);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    // En el celular, Enter es salto de línea y se envía con el botón
    const touch = typeof window.matchMedia === "function" && window.matchMedia("(pointer: coarse)").matches;
    if (event.key === "Enter" && !event.shiftKey && !touch) {
      event.preventDefault();
      submit();
    }
  };

  // Baja al último al abrir, al escribir y cuando llega otro, salvo que esté leyendo más arriba. Traer los anteriores
  // no cambia el último, así que no la mueve.
  const list = useRef<HTMLOListElement>(null);
  const height = useRef<number | null>(null);
  const lastId = shown.at(-1)?.messageId;
  const sending = pending.length;
  useLayoutEffect(() => {
    const element = list.current;
    if (!element) return;
    const before = height.current;
    if (before === null || before - element.scrollTop - element.clientHeight < NEAR_BOTTOM) element.scrollTop = element.scrollHeight;
    height.current = element.scrollHeight;
  }, [lastId, sending]);

  const left = MAX - text.length;
  const who = (m: Message) => (m.senderType === role ? "Tú" : otherName);

  return (
    <section className={styles.chat} aria-labelledby={titleId}>
      <h2 id={titleId} className={styles.title}>
        {title}
      </h2>
      <p role="status" aria-label="Mensajes nuevos" className={styles.hidden}>
        {announced}
      </p>
      {waiting ? (
        <p className={styles.empty}>Cuando un asesor tome tu solicitud, podrás escribirle aquí.</p>
      ) : (
        <>
          {messages.hasNextPage && (
            <Button variant="ghost" onClick={() => void messages.fetchNextPage()} disabled={messages.isFetchingNextPage}>
              Ver mensajes anteriores
            </Button>
          )}
          {messages.error && <Alert tone="error">No pudimos cargar los mensajes. Recarga la página.</Alert>}
          {shown.length + pending.length > 0 ? (
            <ol ref={list} className={styles.messages}>
              {shown.map((m) =>
                m.senderType === "system" ? (
                  <li key={m.messageId} className={styles.system}>
                    {m.body}
                  </li>
                ) : (
                  <li key={m.messageId} className={m.senderType === role ? styles.mine : styles.theirs}>
                    <span className={styles.who}>{`${who(m)}, ${formatHour(m.createdAt)}`}</span>
                    <p className={styles.body}>{m.body}</p>
                    {m.senderType === role && m.readAt && <span className={styles.seen}>Visto</span>}
                  </li>
                ),
              )}
              {pending.map((p) => (
                <li key={`p${p.localId}`} className={styles.mine}>
                  <span className={styles.who}>Tú</span>
                  <p className={styles.body}>{p.body}</p>
                  {p.failed ? (
                    <span className={styles.failed}>
                      <span>No se envió</span>
                      <button type="button" className={styles.retry} onClick={() => void send(p.body, p.quickAction, p.localId)}>
                        Reintentar
                      </button>
                    </span>
                  ) : (
                    <span className={styles.seen}>Enviando…</span>
                  )}
                </li>
              ))}
            </ol>
          ) : (
            open && <p className={styles.empty}>{role === "customer" ? "Escríbele a tu asesor si tienes alguna duda." : "Todavía no hay mensajes."}</p>
          )}
          {closed && <Alert tone="info">{closed}</Alert>}
          {open && !closed ? (
            <form
              className={styles.form}
              onSubmit={(event) => {
                event.preventDefault();
                submit();
              }}
            >
              <label className={styles.label}>
                Escribe un mensaje
                <textarea
                  className={styles.box}
                  value={text}
                  maxLength={MAX}
                  rows={2}
                  aria-describedby={left <= NEAR ? countId : undefined}
                  onChange={(event) => setText(event.target.value)}
                  onKeyDown={onKeyDown}
                />
              </label>
              {left <= NEAR && (
                <p id={countId} className={styles.count}>
                  {left === 1 ? "Te queda 1 carácter." : `Te quedan ${left} caracteres.`}
                </p>
              )}
              <Button type="submit">Enviar</Button>
              {quickActions && <Quick actions={quickActions} onAsk={(question) => void send(question, "ask")} />}
            </form>
          ) : (
            !open && !waiting && <p className={styles.empty}>{closedText}</p>
          )}
        </>
      )}
    </section>
  );
}

/** Confirmar, Ajustar y Cancelar abren lo mismo que los botones de la página; Preguntar envía una pregunta lista. */
function Quick({ actions, onAsk }: { actions: QuickActions; onAsk: (question: string) => void }) {
  const [asking, setAsking] = useState(false);
  const toggleId = useId();
  const items = useRef<(HTMLButtonElement | null)[]>([]);
  const menuId = useId();

  useEffect(() => {
    if (asking) items.current[0]?.focus();
  }, [asking]);

  const close = () => {
    setAsking(false);
    document.getElementById(toggleId)?.focus();
  };

  const onMenuKey = (event: KeyboardEvent<HTMLUListElement>) => {
    const index = items.current.findIndex((item) => item === document.activeElement);
    if (event.key === "Escape") {
      event.preventDefault();
      close();
    } else if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      const step = event.key === "ArrowDown" ? 1 : -1;
      items.current[(index + step + QUESTIONS.length) % QUESTIONS.length]?.focus();
    }
  };

  return (
    <div className={styles.quick} role="group" aria-label="Opciones rápidas">
      {actions.onConfirm && (
        <Button type="button" variant="secondary" onClick={actions.onConfirm}>
          Confirmar
        </Button>
      )}
      <Button type="button" variant="secondary" onClick={actions.onAdjust}>
        Ajustar
      </Button>
      <Button type="button" variant="secondary" onClick={actions.onCancel}>
        Cancelar
      </Button>
      <div className={styles.ask}>
        <Button
          id={toggleId}
          type="button"
          variant="secondary"
          aria-haspopup="menu"
          aria-expanded={asking}
          aria-controls={asking ? menuId : undefined}
          onClick={() => setAsking((value) => !value)}
        >
          Preguntar
        </Button>
        {asking && (
          <ul id={menuId} role="menu" aria-label="Preguntas" className={styles.menu} onKeyDown={onMenuKey}>
            {QUESTIONS.map((question, i) => (
              <li key={question} role="none">
                <button
                  ref={(element) => {
                    items.current[i] = element;
                  }}
                  type="button"
                  role="menuitem"
                  className={styles.menuItem}
                  onClick={() => {
                    setAsking(false);
                    onAsk(question);
                  }}
                >
                  {question}
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
