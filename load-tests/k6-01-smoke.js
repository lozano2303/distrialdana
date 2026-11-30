// K6-01 Humo: 5 usuarios, 1 minuto. Que el script y la API funcionan. Corre antes que todos los demás.
import { GOALS, browse, pause, search, setup, summary } from './flows.js';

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

// Alterna las dos tareas: el humo debe pasar por recorrer y por buscar
export default function (data) {
  if (__ITER % 2 === 0) browse(data);
  else search(data);
  pause();
}
export const handleSummary = summary('k6-01-smoke');
