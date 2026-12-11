// Campaña de ruptura 2026-12-11 (skill romper-proyecto), adaptada a distrialdana.
// Corre dentro de la red del proyecto aislado distrialdana-loadtest:
//   MSYS_NO_PATHCONV=1 docker run --rm --network distrialdana-loadtest_default \
//     -v "C:/dev-kriztoff/distrialdana/pruebas-ruptura/2026-12-11:/work" \
//     -e PERFIL=smoke grafana/k6:2.4.0 run /work/k6-ruptura.js
// Perfiles: smoke | estres (mezcla catálogo + login) | login (solo login, escalones) | fondo (carga ligera para caos)
// Lee /work/endpoints.json. "peso" = % aproximado del tráfico. {slug} y {id} se rellenan solos.
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE || 'http://api:8080';
const PERFIL = __ENV.PERFIL || 'smoke';
const RPS = Number(__ENV.RPS_ESPERADO || 20);
const endpoints = JSON.parse(open('/work/endpoints.json'));
const pesoTotal = endpoints.reduce((s, e) => s + (e.peso || 1), 0);

// 4xx es la API respondiendo bien (login con clave mala = 401). Error = 5xx o sin respuesta.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }));

const escalon = (target) => [{ target, duration: '20s' }, { target, duration: '1m40s' }];

const perfiles = {
  smoke: { executor: 'constant-vus', vus: 2, duration: '1m' },
  estres: {
    executor: 'ramping-arrival-rate', startRate: 1, timeUnit: '1s', preAllocatedVUs: 100, maxVUs: 1500,
    stages: [...escalon(RPS), ...escalon(RPS * 2), ...escalon(RPS * 4), ...escalon(RPS * 8), ...escalon(RPS * 16),
      { target: RPS, duration: '20s' }, { target: RPS, duration: '1m40s' }],
  },
  login: {
    executor: 'ramping-arrival-rate', startRate: 1, timeUnit: '1s', preAllocatedVUs: 50, maxVUs: 600,
    stages: [...escalon(2), ...escalon(5), ...escalon(10), ...escalon(20), ...escalon(40),
      { target: 2, duration: '10s' }, { target: 2, duration: '1m50s' }],
  },
  fondo: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 10), timeUnit: '1s',
    duration: __ENV.DURACION || '5m', preAllocatedVUs: 20, maxVUs: 200 },
};

export const options = {
  scenarios: { [PERFIL]: perfiles[PERFIL] },
  thresholds: {
    'http_req_failed': ['rate<0.01'],
    'http_req_duration{grupo:catalogo}': ['p(95)<500', 'p(99)<1500'],
    'http_req_duration{grupo:auth}': ['p(95)<1000'],
  },
  summaryTrendStats: ['min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

// SOLO=catalogo: la misma mezcla sin el login, para separar lo que aguanta el catálogo de lo que le quita el login
const SOLO = PERFIL === 'login' ? 'auth' : __ENV.SOLO;

function elegir() {
  const e = SOLO ? endpoints.filter((x) => x.grupo === SOLO) : endpoints;
  const total = SOLO ? e.reduce((s, x) => s + x.peso, 0) : pesoTotal;
  let r = Math.random() * total;
  for (const x of e) { r -= x.peso || 1; if (r <= 0) return x; }
  return e[0];
}

export default function () {
  const e = elegir();
  const ruta = e.ruta
    .replace('{slug}', () => `carga-${1 + Math.floor(Math.random() * 1000)}`)
    .replace('{rnd}', () => `${Date.now()}-${Math.floor(Math.random() * 1e9)}`);
  const headers = Object.assign({ 'Content-Type': 'application/json' }, e.headers || {});
  // BOTNET=1: cada petición sale de una IP distinta (ataque distribuido). Tomcat le cree a X-Forwarded-For desde la red de Docker
  if (__ENV.BOTNET) headers['X-Forwarded-For'] = [1, 2, 3, 4].map(() => 1 + Math.floor(Math.random() * 223)).join('.');
  let cuerpo = null;
  if (e.cuerpo) {
    cuerpo = JSON.stringify(e.cuerpo).replace(/\{rnd\}/g, `${__VU}-${__ITER}-${Math.floor(Math.random() * 1e9)}`);
  }
  const res = http.request(e.metodo, `${BASE}${ruta}`, cuerpo, {
    headers, timeout: '30s', tags: { endpoint: `${e.metodo} ${e.nombre || e.ruta}`, grupo: e.grupo },
  });
  check(res, { 'sin 5xx': (r) => r.status < 500, 'responde': (r) => r.status !== 0 });
  if (PERFIL === 'smoke') sleep(1);
}

export function handleSummary(data) {
  const out = __ENV.SALIDA || `k6-${PERFIL}`;
  return { [`/work/resultados/${out}.json`]: JSON.stringify(data, null, 2) };
}
