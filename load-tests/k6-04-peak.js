// K6-04 Pico: las 7:30 a. m., todos entran a la vez. De 50 a 1.200 usuarios en 2 minutos, 15 minutos en total.
import { GOALS, setup, summary, visit } from './flows.js';

export { setup };

const USERS = Number(__ENV.USERS || 1200);

export const options = {
  setupTimeout: '4m',
  scenarios: {
    peak: {
      executor: 'ramping-vus',
      startVUs: 50,
      stages: [
        { duration: '2m', target: USERS },
        { duration: '12m', target: USERS },
        { duration: '1m', target: 0 },
      ],
    },
  },
  thresholds: GOALS,
};

export default visit;
export const handleSummary = summary('k6-04-peak');
