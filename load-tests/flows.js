// Tareas que imitan a una persona en el catálogo (distrialdana-docs, 11-quality/performance-testing.md#mezcla-del-tráfico).
// Recorrer (55 %) y buscar (15 %) se reparten en 78 % y 22 %. Con -e CUSTOMERS=1 cada usuario es un cliente con sesión:
// mira el catálogo con las cajas de su agencia, y el 15 % de las visitas arma el carrito. Las cotizaciones todavía no
// existen. Las imágenes no pasan por la API (las sirve la CDN).
import http from 'k6/http';
import { check, sleep } from 'k6';
import { customer } from './customers.js';

export const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const CATALOG = `${BASE}/api/v1/catalog`;
const CART = `${BASE}/api/v1/quotes/carts/me`;
const CUSTOMERS = __ENV.CUSTOMERS === '1';
const CART_SHARE = 0.15;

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

// Quién es este usuario virtual. Se firma una vez; en la preparación (VU 0) no hay nadie
let me = null;
function self() {
  if (CUSTOMERS && __VU > 0) me ??= customer(__VU);
  return me;
}

// Las cajas que ve un cliente son las de su agencia
function forAgency(url) {
  const who = self();
  return who ? `${url}${url.includes('?') ? '&' : '?'}agencyId=${who.agencyId}` : url;
}

function get(url, name, kind = 'api') {
  const res = http.get(url, { headers: self()?.headers, tags: { name, kind } });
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
  let list = json(get(forAgency(`${CATALOG}/products?partnerId=${partner.partnerId}`), 'GET /products'));
  pause();
  const categories = lines?.items?.[0]?.categories ?? [];
  if (Math.random() < 0.5 && categories.length > 0 && partner.brands?.length > 0) {
    const category = pick(categories);
    const brand = pick(partner.brands);
    list = json(get(forAgency(`${CATALOG}/products?partnerId=${partner.partnerId}&categoryId=${category.categoryId}&brandId=${brand.brandId}`), 'GET /products?brandId'));
    pause();
  }
  const slug = pick(list?.items?.length ? list.items.map((p) => p.slug) : data.slugs);
  get(forAgency(`${CATALOG}/product-pages/${slug}`), 'GET /product-pages/{slug}');
}

// Buscar: escribe las primeras letras, luego la palabra completa, y abre un resultado
export function search(data) {
  const term = pick(TERMS);
  get(forAgency(`${CATALOG}/products?q=${encodeURIComponent(term.slice(0, 2 + Math.floor(Math.random() * 3)))}`), 'GET /products?q', 'search');
  pause(0.5, 1.5);
  const found = json(get(forAgency(`${CATALOG}/products?q=${encodeURIComponent(term)}`), 'GET /products?q', 'search'));
  pause();
  const slug = found?.items?.length ? pick(found.items).slug : pick(data.slugs);
  get(forAgency(`${CATALOG}/product-pages/${slug}`), 'GET /product-pages/{slug}');
}

// Un cambio del carrito con la versión que se vio. 409 (no alcanzan las cajas) es una respuesta buena. El cuerpo va en
// texto: si va vacío, k6 no debe mandar nada
export function changeCart(method, path, etag, body, who = self()) {
  const res = http.request(method, `${CART}${path}`, body ? JSON.stringify(body) : null, {
    headers: { ...who.headers, 'If-Match': etag, 'Content-Type': 'application/json' },
    tags: { name: `${method} /carts/me${path.replace(/[0-9a-f-]{36}/, '{id}')}`, kind: 'cart' },
  });
  return res;
}

export function seeCart(who = self()) {
  return http.get(CART, { headers: who.headers, tags: { name: 'GET /carts/me', kind: 'cart' } });
}

// Armar el carrito: abre un producto, agrega unas cajas, suma otra y a veces quita algo, como lo hace la web
export function cart(data) {
  const seen = seeCart();
  check(seen, { 'GET /carts/me 200': (r) => r.status === 200 });
  get(`${BASE}/api/v1/customers/me/business-registration`, 'GET /customers/me/business-registration');
  let items = json(seen)?.items ?? [];
  let etag = seen.headers.Etag;
  pause();
  const product = json(get(forAgency(`${CATALOG}/product-pages/${pick(data.slugs)}`), 'GET /product-pages/{slug}'));
  const choices = (product?.presentations ?? []).filter((p) => p.availableBoxes > 0);
  pause();
  if (choices.length === 0) return;
  const { presentationId } = pick(choices);
  const save = (method, path, body) => {
    const res = changeCart(method, path, etag, body);
    check(res, { [`${method} carrito 200 o 409`]: (r) => r.status === 200 || r.status === 409 });
    if (res.status === 200) {
      items = json(res)?.items ?? [];
      etag = res.headers.Etag;
    }
    pause();
  };
  const boxes = 1 + Math.floor(Math.random() * 3);
  save('PUT', `/items/${presentationId}`, { boxes });
  if (Math.random() < 0.5) save('PUT', `/items/${presentationId}`, { boxes: boxes + 1 });
  // Un carrito normal tiene pocos productos: al pasar de 10 lo vacía
  if (items.length > 10) save('DELETE', '/items');
  else if (items.length > 0 && Math.random() < 0.3) save('DELETE', `/items/${pick(items).presentationId}`);
}

export function visit(data) {
  if (CUSTOMERS && Math.random() < CART_SHARE) cart(data);
  else if (Math.random() < 0.78) browse(data);
  else search(data);
  pause();
}

// Metas de RNF-REN-02 y RNF-REN-03; errores: 5xx o sin respuesta, menos del 1 %
export const GOALS = {
  'http_req_duration{kind:api}': ['p(95)<500'],
  'http_req_duration{kind:search}': ['p(95)<1000'],
  'http_req_failed{kind:api}': ['rate<0.01'],
  'http_req_failed{kind:search}': ['rate<0.01'],
  ...(CUSTOMERS && { 'http_req_duration{kind:cart}': ['p(95)<500'], 'http_req_failed{kind:cart}': ['rate<0.01'] }),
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
    ...(CUSTOMERS ? [`p95 del carrito: ${p95('http_req_duration{kind:cart}')} ms; errores: ${rate('http_req_failed{kind:cart}')} %`] : []),
    `Errores de la API: ${rate('http_req_failed{kind:api}')} %; de la búsqueda: ${rate('http_req_failed{kind:search}')} %`,
    `Usuarios máximos: ${m.vus_max?.values?.max ?? 0}`,
    'Metas:',
    ...thresholds,
    '',
  ].join('\n');
}
