// Tareas que imitan a una persona en el catálogo (distrialdana-docs, 11-quality/performance-testing.md#mezcla-del-tráfico).
// Por ahora solo existe el catálogo: recorrer (55 %) y buscar (15 %) se reparten en 78 % y 22 %.
// El carrito y las cotizaciones entran con la v0.2. Las imágenes no pasan por la API (las sirve la CDN).
import http from 'k6/http';
import { check, sleep } from 'k6';

export const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const CATALOG = `${BASE}/api/v1/catalog`;

// 409 y 429 son la plataforma haciendo su trabajo: no cuentan como error
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 409, 429));

// Lo que escribe un tendero: con y sin tildes, palabras del catálogo de carga y de la semilla
const TERMS = [
  'galletas', 'chocolatina', 'caramelos', 'bombón', 'bombon', 'gomitas', 'turrón', 'turron',
  'arroz', 'pasta', 'atún', 'atun', 'lentejas', 'fríjol', 'frijol', 'aceite', 'café', 'cafe', 'panela',
  'jabón', 'jabon', 'detergente', 'lavaplatos', 'champú', 'champu', 'crema dental',
  'maracuyá', 'maracuya', 'limón', 'limon', 'arequipe', 'guanábana', 'guanabana', 'piña', 'pina',
  'galletas de limon', 'jugo maracuya', 'jabon avena',
];

export function pause(min = 3, max = 8) {
  sleep(min + Math.random() * (max - min));
}

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

function get(url, name, kind = 'api') {
  const res = http.get(url, { tags: { name, kind } });
  check(res, { [`${name} 200`]: (r) => r.status === 200 });
  return res;
}

function json(res) {
  try {
    return res.json();
  } catch {
    return null;
  }
}

// Espera a la API y junta líneas, aliados y slugs para que las tareas elijan al azar
export function setup() {
  for (let i = 0; i < 90; i++) {
    const health = http.get(`${BASE}/actuator/health`, { tags: { name: 'setup' } });
    if (health.status === 200) break;
    sleep(2);
  }
  const lines = json(http.get(`${CATALOG}/lines`, { tags: { name: 'setup' } }))?.items ?? [];
  const partners = json(http.get(`${CATALOG}/partners`, { tags: { name: 'setup' } }))?.items ?? [];
  const slugs = [];
  for (let page = 0; page < 10; page++) {
    const res = json(http.get(`${CATALOG}/products?size=100&page=${page}`, { tags: { name: 'setup' } }));
    (res?.items ?? []).forEach((p) => slugs.push(p.slug));
    if (!res || page + 1 >= res.page.totalPages) break;
  }
  if (lines.length === 0 || partners.length === 0 || slugs.length === 0) {
    throw new Error(`El catálogo no respondió: ${lines.length} líneas, ${partners.length} aliados, ${slugs.length} productos`);
  }
  return { lineIds: lines.map((l) => l.lineId), partners, slugs };
}

// Recorrer: el inicio con la tira de las líneas, los aliados de una línea, la página del aliado (sus categorías con
// cuántos productos y su lista) y el detalle de un producto. La mitad de las veces filtra además por una categoría y
// una marca (12-ux-ui/catalog-redesign.md#carga-con-k6)
export function browse(data) {
  get(`${CATALOG}/lines`, 'GET /lines');
  get(`${CATALOG}/lines/showcase`, 'GET /lines/showcase');
  pause();
  const lineId = pick(data.lineIds);
  get(`${CATALOG}/partners?lineId=${lineId}`, 'GET /partners');
  pause();
  const partner = pick(data.partners.filter((p) => p.lineId === lineId)) ?? pick(data.partners);
  const lines = json(get(`${CATALOG}/lines?partnerId=${partner.partnerId}`, 'GET /lines?partnerId'));
  let list = json(get(`${CATALOG}/products?partnerId=${partner.partnerId}`, 'GET /products'));
  pause();
  const categories = lines?.items?.[0]?.categories ?? [];
  if (Math.random() < 0.5 && categories.length > 0 && partner.brands?.length > 0) {
    const category = pick(categories);
    const brand = pick(partner.brands);
    list = json(get(`${CATALOG}/products?partnerId=${partner.partnerId}&categoryId=${category.categoryId}&brandId=${brand.brandId}`, 'GET /products?brandId'));
    pause();
  }
  const slug = pick(list?.items?.length ? list.items.map((p) => p.slug) : data.slugs);
  get(`${CATALOG}/product-pages/${slug}`, 'GET /product-pages/{slug}');
}

// Buscar: escribe las primeras letras, luego la palabra completa, y abre un resultado
export function search(data) {
  const term = pick(TERMS);
  get(`${CATALOG}/products?q=${encodeURIComponent(term.slice(0, 2 + Math.floor(Math.random() * 3)))}`, 'GET /products?q', 'search');
  pause(0.5, 1.5);
  const found = json(get(`${CATALOG}/products?q=${encodeURIComponent(term)}`, 'GET /products?q', 'search'));
  pause();
  const slug = found?.items?.length ? pick(found.items).slug : pick(data.slugs);
  get(`${CATALOG}/product-pages/${slug}`, 'GET /product-pages/{slug}');
}

export function visit(data) {
  if (Math.random() < 0.78) browse(data);
  else search(data);
  pause();
}

// Metas de RNF-REN-02 y RNF-REN-03; errores: 5xx o sin respuesta, menos del 1 %
export const GOALS = {
  'http_req_duration{kind:api}': ['p(95)<500'],
  'http_req_duration{kind:search}': ['p(95)<1000'],
  'http_req_failed{kind:api}': ['rate<0.01'],
  'http_req_failed{kind:search}': ['rate<0.01'],
};

export function summary(name) {
  return (data) => ({
    stdout: textSummary(data),
    [`/results/${name}.json`]: JSON.stringify(data, null, 2),
  });
}

function textSummary(data) {
  const m = data.metrics;
  const p95 = (key) => m[key]?.values?.['p(95)']?.toFixed(0) ?? '—';
  const rate = (key) => ((m[key]?.values?.rate ?? 0) * 100).toFixed(2);
  const thresholds = Object.entries(m)
    .filter(([, v]) => v.thresholds)
    .flatMap(([k, v]) => Object.entries(v.thresholds).map(([t, r]) => `  ${r.ok ? 'pasa   ' : 'NO PASA'}  ${k}  ${t}`));
  return [
    '',
    `Peticiones: ${m.http_reqs?.values?.count ?? 0} (${(m.http_reqs?.values?.rate ?? 0).toFixed(1)}/s, con las de preparación)`,
    `p95 de la API: ${p95('http_req_duration{kind:api}')} ms`,
    `p95 de la búsqueda: ${p95('http_req_duration{kind:search}')} ms`,
    `Errores de la API: ${rate('http_req_failed{kind:api}')} %; de la búsqueda: ${rate('http_req_failed{kind:search}')} %`,
    `Usuarios máximos: ${m.vus_max?.values?.max ?? 0}`,
    'Metas:',
    ...thresholds,
    '',
  ].join('\n');
}
