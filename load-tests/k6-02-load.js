// K6-02 Carga: el uso normal, 400 usuarios durante 30 minutos. ¿Cumple las metas?
// -e USERS=... y -e DURATION=... cambian los usuarios y la duración.
import { GOALS, setup, summary, visit } from './flows.js';

export { setup };

const USERS = Number(__ENV.USERS || 400);
const DURATION = __ENV.DURATION || '30m';

export const options = {
  setupTimeout: '4m',
  scenarios: {
    load: {
      executor: 'ramping-vus',
      stages: [
        { duration: '2m', target: USERS },
        { duration: DURATION, target: USERS },
        { duration: '1m', target: 0 },
      ],
    },
  },
  thresholds: GOALS,
};

export default visit;
export const handleSummary = summary('k6-02-load');
