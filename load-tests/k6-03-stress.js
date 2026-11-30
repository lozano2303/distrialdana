// K6-03 Estrés: sube de a STEP usuarios cada 2 minutos, de START a MAX (por defecto, de 200 a 3.000 de a 300).
// ¿Dónde se rompe y qué se rompe primero? Al final baja a START y se queda 5 minutos: ¿vuelven las metas de K6-02
// sin reiniciar nada? (RNF-SEG-11)
// Aquí las metas solo se registran: que no se cumplan con el máximo es lo esperado, y k6 termina con código 99.
// El punto de quiebre se lee en la serie de tiempo (results/k6-03-stress.csv.gz).
import { GOALS, setup, summary, visit } from './flows.js';

export { setup };

const START = Number(__ENV.START || 200);
const MAX = Number(__ENV.MAX || 3000);
const STEP = Number(__ENV.STEP || 300);
const steps = [];
for (let users = START + STEP; users < MAX; users += STEP) steps.push({ duration: '2m', target: users });

export const options = {
  setupTimeout: '4m',
  scenarios: {
    stress: {
      executor: 'ramping-vus',
      stages: [
        { duration: '1m', target: START },
        ...steps,
        { duration: '2m', target: MAX },
        { duration: '1m', target: START },
        { duration: '5m', target: START },
        { duration: '30s', target: 0 },
      ],
    },
  },
  thresholds: GOALS,
};

export default visit;
export const handleSummary = summary('k6-03-stress');
