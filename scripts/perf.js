import http from 'k6/http';
import { check, sleep } from 'k6';

/**
 * Escenario adversarial del requisito:
 * - 50 GET concurrentes durante 2 minutos.
 * - 50 pagos en curso al inicio, con el core simulado a 3 s.
 * - 50 pagos de 10.000 = 500.000, por debajo de la deuda inicial.
 *
 * Ejecutar con el backend en CORE_DELAY_MS=3000 y la base recién sembrada.
 */
export const options = {
  scenarios: {
    estado: {
      executor: 'constant-vus',
      vus: 50,
      duration: '2m',
      exec: 'estado',
    },
    pagos: {
      executor: 'per-vu-iterations',
      vus: 50,
      iterations: 1,
      maxDuration: '20s',
      exec: 'pago',
    },
  },
  thresholds: {
    'http_req_duration{scenario:estado}': ['p(95)<150'],
    'http_req_failed{scenario:estado}': ['rate<0.01'],
  },
};

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const TARJETA = __ENV.TARJETA || 'TC-118204';
const CABECERAS = {
  'X-Cliente-Id': 'P-3017',
  'Content-Type': 'application/json',
};

export function estado() {
  const respuesta = http.get(`${BASE}/v1/tarjetas/${TARJETA}/estado`, {
    headers: CABECERAS,
    tags: { name: 'estado' },
  });
  check(respuesta, { 'estado 200': (r) => r.status === 200 });
  sleep(0.1);
}

export function pago() {
  const clave = `k6-${__VU}-${__ITER}-${Date.now()}`;
  const respuesta = http.post(
    `${BASE}/v1/tarjetas/${TARJETA}/pagos`,
    JSON.stringify({ cuentaOrigen: '00451239908', monto: 10000 }),
    {
      headers: { ...CABECERAS, 'Idempotency-Key': clave },
      tags: { name: 'pago' },
    },
  );
  check(respuesta, { 'pago 201': (r) => r.status === 201 });
}
