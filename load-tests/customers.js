// Los clientes ficticios de data/customers.sql. Su sesión ya está abierta en la base, así que el token se firma aquí, con
// la llave de la API de la prueba: entrar con contraseña cuesta 50 ms de Argon2 por persona y mediría el login, no el
// carrito. La llave es la del .env local; nunca la de QA ni la de producción.
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';

const SECRET = __ENV.DISTRIALDANA_SECURITY_JWT_SECRET;
const HOURS = 4;
export const TOTAL = 4000;

const id = (prefix, n) => `${prefix}-0000-7000-8000-${n.toString(16).padStart(12, '0')}`;
const part = (value) => encoding.b64encode(JSON.stringify(value), 'rawurl');

/** El cliente n, de 1 a TOTAL. Los 1.000 primeros son de la agencia 1. */
export function customer(n) {
  if (!SECRET) throw new Error('Falta DISTRIALDANA_SECURITY_JWT_SECRET');
  const now = Math.floor(Date.now() / 1000);
  const body = `${part({ alg: 'HS256' })}.${part({
    sub: id('c0000000', n), jti: id('c1000000', n), roles: ['customer'], iat: now, exp: now + HOURS * 3600,
  })}`;
  const token = `${body}.${crypto.hmac('sha256', SECRET, body, 'base64rawurl')}`;
  return { n, token, agencyId: n <= 1000 ? 1 : ((n - 1) % 4) + 1, headers: { Authorization: `Bearer ${token}` } };
}
