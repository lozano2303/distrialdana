// K6-03 Estrés: de 200 usuarios hacia arriba, de a 300 cada 2 minutos hasta 3.000. ¿Dónde se rompe y qué se rompe primero?
// Al final baja a 200 y se queda 5 minutos: ¿vuelven las metas de K6-02 sin reiniciar nada? (RNF-SEG-11)
// Aquí las metas solo se registran: que no se cumplan con 3.000 usuarios es lo esperado, y k6 termina con código 99.
// El punto de quiebre se lee en la serie de tiempo (results/k6-03-stress.csv.gz).
import { GOALS, setup, summary, visit } from './flows.js';

export { setup };

const steps = [];
for (let users = 500; users <= 3000; users += 300) steps.push({ duration: '2m', target: users });

export const options = {
  setupTimeout: '4m',
  scenarios: {
    stress: {
      executor: 'ramping-vus',
      stages: [
        { duration: '1m', target: 200 },
        ...steps,
        { duration: '2m', target: 3000 },
        { duration: '1m', target: 200 },
        { duration: '5m', target: 200 },
        { duration: '30s', target: 0 },
      ],
    },
  },
  thresholds: GOALS,
};

export default visit;
export const handleSummary = summary('k6-03-stress');
