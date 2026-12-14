// K6-01 Humo: 5 usuarios, 1 minuto. Que el script y la API funcionan. Corre antes que todos los demás.
import { GOALS, browse, cart, pause, search, setup, summary } from './flows.js';

export { setup };

export const options = {
  setupTimeout: '4m',
  scenarios: {
    smoke: { executor: 'constant-vus', vus: 5, duration: '1m' },
  },
  thresholds: {
    ...GOALS,
    checks: ['rate==1'],
  },
};

// Alterna las tareas: el humo debe pasar por todas. El carrito, solo con -e CUSTOMERS=1
const TASKS = __ENV.CUSTOMERS === '1' ? [cart, browse, search] : [browse, search];
export default function (data) {
  TASKS[(__ITER + __VU) % TASKS.length](data);
  pause();
}
export const handleSummary = summary('k6-01-smoke');
