import type { QuotesSchemas } from "@distrialdana/api-client";

import { json } from "./fakeServer";

type Message = QuotesSchemas["Message"];
type Quote = QuotesSchemas["Quote"];

// El chat de una cotización como lo responde la API (07-quotes.yaml, tag chat; HU-QUO-008). Todos los datos son ficticios.

/** Una hora fija y creciente para cada mensaje: el 15 de diciembre desde las 3:00 p. m. de Colombia. */
const at = (minute: number) => new Date(Date.UTC(2026, 11, 15, 20, minute)).toISOString();

/** @param me quién usa la pantalla: sus mensajes son los propios */
export function fakeChat(me: "customer" | "advisor") {
  const state = {
    /** Del más viejo al más nuevo. */
    messages: [] as Message[],
    /** Lo que mandó la web al escribir. */
    sent: [] as { body: string; quickAction?: "ask" }[],
    /** Cuántas veces marcó como leído. */
    reads: 0,
    /** La respuesta del siguiente envío, para simular una falla. */
    nextSend: undefined as Response | undefined,
  };
  let minute = 0;

  /** Un mensaje para la conversación; no se guarda solo. */
  const message = (senderType: Message["senderType"], body: string, overrides: Partial<Message> = {}): Message => {
    minute += 1;
    return {
      messageId: `0190b000-0000-7000-8000-${String(minute).padStart(12, "0")}`,
      senderType,
      body,
      quickAction: null,
      readAt: null,
      createdAt: at(minute),
      ...overrides,
    };
  };

  const say = (senderType: Message["senderType"], body: string, overrides: Partial<Message> = {}) => {
    const saved = message(senderType, body, overrides);
    state.messages.push(saved);
    return saved;
  };

  const problem = (status: number, code: string, detail: string, extra: object = {}) => json(status, { status, code, title: detail, detail, ...extra });

  /** Las rutas de /quotes/{quoteId}/messages. */
  async function handle(request: Request, quote: Quote): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === "POST" && url.pathname.endsWith("/messages/read")) {
      state.reads += 1;
      const other = me === "customer" ? "advisor" : "customer";
      for (const m of state.messages) if (m.senderType === other && !m.readAt) m.readAt = new Date().toISOString();
      return new Response(null, { status: 204 });
    }
    if (request.method === "POST") {
      const next = state.nextSend;
      state.nextSend = undefined;
      if (next) return next;
      const open = quote.status === "priced" || (quote.status === "in_review" && quote.advisorName != null);
      if (!open) return problem(409, "chat_closed", "Esta cotización terminó.", { quoteStatus: quote.status });
      const body = (await request.json()) as { body: string; quickAction?: "ask" };
      state.sent.push(body);
      return json(201, say(me, body.body.trim(), { quickAction: body.quickAction ?? null }));
    }
    const limit = Number(url.searchParams.get("limit") ?? 20);
    const after = Number(url.searchParams.get("after") ?? 0);
    const newest = [...state.messages].reverse();
    const items = newest.slice(after, after + limit);
    return json(200, { items, nextCursor: after + limit < newest.length ? String(after + limit) : null });
  }

  return { state, message, say, handle };
}
