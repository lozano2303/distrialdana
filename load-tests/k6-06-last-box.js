// K6-06 La última caja: 500 clientes de la misma agencia piden 1 caja a la vez de una presentación con 10 (RNF-CON-01).
// Pasa si quedan apartadas exactamente 10, las demás respuestas son 409 y no hay ninguna 5xx. La reserva dura 5 minutos:
// para repetirla antes, run-cart.sh suelta las cajas.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { customer } from './customers.js';
import { BASE, changeCart, seeCart } from './flows.js';

const BUYERS = Number(__ENV.BUYERS || 500);
const BOXES = 10;
const PAGE = `${BASE}/api/v1/catalog/product-pages/ultima-caja?agencyId=1`;

const reserved = new Counter('reserved');
const soldOut = new Counter('sold_out');
// Esperó demasiado un bloqueo: también es 409, pero la persona tiene que repetir
const conflict = new Counter('lock_conflict');
const other = new Counter('unexpected');
const took = new Trend('put_duration', true);

export const options = {
  setupTimeout: '4m',
  scenarios: { rush: { executor: 'per-vu-iterations', vus: BUYERS, iterations: 1, maxDuration: '2m' } },
  thresholds: { reserved: [`count==${BOXES}`], unexpected: ['count==0'], checks: ['rate==1'] },
};

const boxesLeft = () => http.get(PAGE, { headers: customer(1).headers }).json().presentations[0];

export function setup() {
  for (let i = 0; i < 90 && http.get(`${BASE}/actuator/health`).status !== 200; i++) sleep(2);
  const { presentationId, availableBoxes } = boxesLeft();
  if (availableBoxes !== BOXES) throw new Error(`Debe haber ${BOXES} cajas libres y hay ${availableBoxes}`);
  return { presentationId, at: Date.now() + 20_000 };
}

export default function ({ presentationId, at }) {
  const who = customer(__VU);
  const seen = seeCart(who);
  // Todos a la misma hora
  sleep(Math.max(0, (at - Date.now()) / 1000));
  const res = changeCart('PUT', `/items/${presentationId}`, seen.headers.Etag, { boxes: 1 }, who);
  took.add(res.timings.duration);
  const code = res.status === 409 ? res.json().code : null;
  if (res.status === 200) reserved.add(1);
  else if (code === 'stock_not_available') soldOut.add(1);
  else if (code === 'conflict') conflict.add(1);
  else {
    other.add(1);
    console.error(`Respuesta inesperada ${res.status}: ${String(res.body).slice(0, 200)}`);
  }
}

export function teardown() {
  check(boxesLeft(), { 'no queda ninguna caja, ni faltan': (p) => p.availableBoxes === 0 && p.soldOut });
}

export function handleSummary(data) {
  const count = (name) => data.metrics[name]?.values.count ?? 0;
  const ms = (key) => Math.round(data.metrics.put_duration?.values[key] ?? 0);
  return {
    stdout: [
      '',
      `Apartadas: ${count('reserved')} de ${BOXES}`,
      `409 sin cajas: ${count('sold_out')}; 409 por esperar demasiado: ${count('lock_conflict')}; inesperadas: ${count('unexpected')}`,
      `Respuesta: mediana ${ms('med')} ms, p95 ${ms('p(95)')} ms, máximo ${ms('max')} ms`,
      `Metas: ${Object.values(data.metrics).flatMap((m) => Object.values(m.thresholds ?? {})).every((t) => t.ok) ? 'pasan' : 'NO PASAN'}`,
      '',
    ].join('\n'),
    '/results/k6-06-last-box.json': JSON.stringify(data, null, 2),
  };
}
