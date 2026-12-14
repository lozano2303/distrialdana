// K6-07, solo el stock: WATCHERS conexiones STOMP mirando cajas mientras BUYERS clientes las apartan (RNF-TRE-03). El chat
// se mide cuando existan las cotizaciones. Se miden dos tiempos:
// - stock_visible: desde que el comprador manda el cambio hasta que otra conexión recibe el número nuevo. Es el de la meta
// - fan_out: desde que el tiempo real arma el mensaje hasta que llega a cada una de las demás conexiones
import exec from 'k6/execution';
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { WebSocket } from 'k6/websockets';
import { customer } from './customers.js';
import { BASE } from './flows.js';

const WATCHERS = Number(__ENV.WATCHERS || 1000);
// Hasta 50: cada uno con su cuenta, de la 901 a la 950, y otra que mira, de la 951 a la 1.000
const BUYERS = Math.min(50, Number(__ENV.BUYERS || 50));
const SECONDS = Number(__ENV.SECONDS || 600);
const RAMP = 60;
const WS = __ENV.WS_URL || 'ws://realtime:8090/ws';
const CART = `${BASE}/api/v1/quotes/carts/me`;

const visible = new Trend('stock_visible', true);
const fanOut = new Trend('fan_out', true);
const missed = new Counter('missed');
const dropped = new Counter('dropped');
const denied = new Counter('denied');
const received = new Counter('stock_messages');

export const options = {
  setupTimeout: '4m',
  scenarios: {
    watchers: { executor: 'per-vu-iterations', exec: 'watch', vus: WATCHERS, iterations: 1, maxDuration: `${SECONDS + 120}s` },
    buyers: { executor: 'per-vu-iterations', exec: 'buy', vus: BUYERS, iterations: 1, startTime: `${RAMP + 10}s`, maxDuration: `${SECONDS + 60}s` },
  },
  thresholds: {
    stock_visible: ['p(95)<3000'],
    missed: ['count==0'],
    dropped: ['count==0'],
    denied: ['count==0'],
    'http_req_duration{kind:cart}': ['p(95)<500'],
    'http_req_failed{kind:cart}': ['rate<0.01'],
  },
};

const stockOf = (id) => `/topic/catalog/agencies/1/presentations/${id}/stock`;

export function setup() {
  for (let i = 0; i < 90 && http.get(`${BASE}/actuator/health`).status !== 200; i++) sleep(2);
  const page = http.get(`${BASE}/api/v1/catalog/product-pages/stock-en-vivo?agencyId=1`, { headers: customer(1).headers });
  return { ids: page.json().presentations.map((p) => p.presentationId), endsAt: Date.now() + SECONDS * 1000 };
}

/** Una conexión STOMP como la de la web: token en el CONNECT, latidos de 10 s y las suscripciones. */
function connect(who, destinations, { onReady, onMessage }) {
  const ws = new WebSocket(WS);
  let closing = false;
  let beat;
  const frame = (command, headers) => `${command}\n${Object.entries(headers).map(([k, v]) => `${k}:${v}`).join('\n')}\n\n\0`;
  ws.onopen = () => ws.send(frame('CONNECT', { 'accept-version': '1.2', host: 'distrialdana', 'heart-beat': '10000,10000', ...who.headers }));
  ws.onmessage = ({ data }) => {
    if (data.startsWith('CONNECTED')) {
      beat = setInterval(() => ws.send('\n'), 10_000);
      ['/user/queue/errors', ...destinations].forEach((destination, i) => ws.send(frame('SUBSCRIBE', { id: `s${i}`, destination })));
      onReady?.();
    } else if (data.startsWith('MESSAGE')) {
      const message = JSON.parse(data.slice(data.indexOf('\n\n') + 2, data.lastIndexOf('\0')));
      if (message.type === 'subscription_denied') denied.add(1);
      else onMessage(message);
    }
  };
  ws.onclose = () => {
    clearInterval(beat);
    if (!closing) dropped.add(1);
  };
  return () => {
    closing = true;
    ws.close();
  };
}

/** Alguien con un producto abierto: escucha 3 presentaciones y su carrito. */
export function watch({ ids, endsAt }) {
  const turn = exec.scenario.iterationInTest;
  // Las conexiones llegan repartidas en el primer minuto
  sleep((RAMP * turn) / WATCHERS);
  const mine = [0, 1, 2].map((i) => stockOf(ids[(turn + i * 17) % ids.length]));
  const close = connect(customer(1 + (turn % 900)), [...mine, '/user/queue/cart'], {
    onMessage: ({ type, occurredAt }) => {
      if (type !== 'stock_changed') return;
      received.add(1);
      fanOut.add(Date.now() - Date.parse(occurredAt));
    },
  });
  setTimeout(close, Math.max(0, endsAt - Date.now()) + 5_000);
}

/** Cambia las cajas de su presentación cada 3 a 8 segundos, y otra conexión mide cuánto tarda en verse. */
export function buy({ ids, endsAt }) {
  // __VU no es seguido dentro de un escenario: dos compradores caerían en la misma cuenta
  const turn = exec.scenario.iterationInTest;
  const id = ids[turn % ids.length];
  const buyer = customer(901 + turn);
  let etag = http.get(CART, { headers: buyer.headers, tags: { kind: 'cart' } }).headers.Etag;
  let boxes = 1;
  let waiting = null;

  const close = connect(customer(951 + turn), [stockOf(id)], {
    onReady: () => setTimeout(change, 2_000),
    onMessage: () => {
      if (waiting === null) return;
      visible.add(Date.now() - waiting);
      waiting = null;
    },
  });

  function change() {
    if (waiting !== null) missed.add(1);
    if (Date.now() > endsAt) {
      close();
      return;
    }
    boxes = (boxes % 5) + 1;
    waiting = Date.now();
    http
      .asyncRequest('PUT', `${CART}/items/${id}`, JSON.stringify({ boxes }), {
        headers: { ...buyer.headers, 'If-Match': etag, 'Content-Type': 'application/json' },
        tags: { name: 'PUT /carts/me/items/{id}', kind: 'cart' },
      })
      .then((res) => {
        check(res, { 'PUT carrito 200': (r) => r.status === 200 });
        if (res.status === 200) etag = res.headers.Etag;
        else {
          waiting = null;
          console.error(`El PUT respondió ${res.status}: ${String(res.body).slice(0, 200)}`);
        }
        setTimeout(change, 3_000 + Math.random() * 5_000);
      });
  }
}

export function handleSummary(data) {
  const ms = (name, key) => Math.round(data.metrics[name]?.values[key] ?? 0);
  const count = (name) => data.metrics[name]?.values.count ?? 0;
  const times = (name) => `mediana ${ms(name, 'med')} ms, p95 ${ms(name, 'p(95)')} ms, máximo ${ms(name, 'max')} ms`;
  return {
    stdout: [
      '',
      `Stock visible en otro equipo: ${times('stock_visible')}`,
      `Reparto a las demás conexiones: ${times('fan_out')}; ${count('stock_messages')} mensajes`,
      `Guardar el cambio (PUT): p95 ${ms('http_req_duration{kind:cart}', 'p(95)')} ms`,
      `Sin ver a tiempo: ${count('missed')}; conexiones caídas: ${count('dropped')}; suscripciones negadas: ${count('denied')}`,
      `Metas: ${Object.values(data.metrics).flatMap((m) => Object.values(m.thresholds ?? {})).every((t) => t.ok) ? 'pasan' : 'NO PASAN'}`,
      '',
    ].join('\n'),
    '/results/k6-07-live-stock.json': JSON.stringify(data, null, 2),
  };
}
