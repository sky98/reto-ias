# Pagar tarjeta de crédito — Banco Guayacán

Corte vertical full-stack del flujo «Pagar tarjeta de crédito»: API reactiva con
persistencia, pantalla Angular y análisis del incidente del 15 de diciembre.

## Stack

- **Backend:** Java 21, Spring Boot 3.5.4, WebFlux, R2DBC PostgreSQL 16,
  scaffold Bancolombia Clean Architecture 3.24.0 recortado a 5 módulos.
- **Frontend:** Angular 22 (standalone, signals, reactive forms), TypeScript,
  RxJS, Vitest y axe-core.
- **Infraestructura:** Docker Compose (PostgreSQL + backend + frontend Nginx) y
  Makefile.

## Arranque rápido

Requisitos: Docker y Docker Compose.

```bash
make up
```

- Pantalla: <http://localhost:8081>
- API: <http://localhost:8080>
- Health: <http://localhost:8080/actuator/health>

El primer arranque compila el backend con Gradle 8.14.3 y el frontend con Node
24 dentro de Docker; no necesitas JDK ni Node en el host.

```bash
make down     # detiene
make reset    # borra el volumen y vuelve a sembrar
make logs     # sigue los logs
make ps       # estado
```

## Pruebas

```bash
make test        # backend (31) + frontend (14)
make test-back   # 9 dominio + 16 contrato/concurrencia/idempotencia + 6 arquitectura
make test-front  # 14 pruebas, incluida la revisión axe
make test-a11y   # solo la revisión automática de accesibilidad (axe-core)
```

- Las pruebas de backend usan el PostgreSQL de Compose; `make test-back` levanta
  la base con `--wait` y ejecuta Gradle en el contenedor.
- Las pruebas de frontend usan Node del host (Node 26 es compatible con Angular
  22) y jsdom.
- Testcontainers se evaluó, pero Testcontainers 1.21.x negocia con API Docker
  1.32 y el Docker 29 local exige 1.40. Por eso las pruebas de integración usan
  el PostgreSQL de Compose. Ver `DECISIONES.md`.

## API

Todas las llamadas llevan `X-Cliente-Id`. La sesión simulada es `P-3017`.

### Consultar estado

```bash
curl -s -H 'X-Cliente-Id: P-3017' \
  http://localhost:8080/v1/tarjetas/TC-118204/estado
```

Devuelve la tarjeta enmascarada, la situación, el pendiente por concepto, el
pago mínimo, el pago total y el cupo disponible.

### Pagar

```bash
curl -s -X POST \
  -H 'X-Cliente-Id: P-3017' \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 7f3c2f5e-2d7b-4f0e-9a5e-1b2c3d4e5f60' \
  -d '{"cuentaOrigen":"00451239908","monto":500000}' \
  http://localhost:8080/v1/tarjetas/TC-118204/pagos
```

Respuesta `201` con el pago, la **imputación** (qué concepto cubrió el pago) y
el estado actualizado. La cuenta se devuelve como `XXXXXXX9908`.

### Errores del contrato

Formato uniforme:

```json
{
  "codigo": "PAGO_EXCEDE_DEUDA",
  "mensaje": "El monto supera el pago total pendiente",
  "campos": [{"campo": "monto", "mensaje": "No puede superar el pago total pendiente"}],
  "detalle": {"pagoTotalPendiente": 3909720}
}
```

| Código | HTTP |
|---|---|
| `DATOS_INVALIDOS` | 400 |
| `CLIENTE_NO_AUTENTICADO` | 401 |
| `TARJETA_NO_AUTORIZADA`, `CUENTA_NO_AUTORIZADA` | 403 |
| `TARJETA_EN_COBRO_JURIDICO`, `MONTO_NO_PERMITIDO`, `PAGO_EXCEDE_DEUDA`, `FONDOS_INSUFICIENTES` | 422 |
| `PAGO_EN_PROCESO`, `IDEMPOTENCY_CONFLICT` | 409 |
| `CORE_NO_DISPONIBLE` | 503 |

## Datos y reloj

- Las 5 tarjetas y los 5 pagos del enunciado se cargan con `schema.sql` y
  `data.sql`.
- Se generan 300 pagos históricos `APLICADO` de `TC-118204` entre 2018 y el
  29-nov-2026. Son anteriores al corte: **no afectan el pendiente** y existen
  para volumen y para castigar consultas sin filtro de fecha.
- El corte es el 30-nov-2026; en hora Colombia termina el
  `2026-12-01T05:00:00Z`. El pago del `2026-12-01T03:20:00Z` es del 30-nov
  22:20 en Colombia y ya está incluido en los valores al corte.
- El reloj por defecto está fijo en `2026-12-16T15:00:00Z`, el instante de los
  datos, para que los ejemplos del contrato sean reproducibles. Para tiempo
  real: `RELOJ_MODO=sistema`.

## Reglas de negocio implementadas

1. Imputación en orden: mora → manejo → corriente → capital facturado → capital
   no facturado. Un concepto se cubre completo antes de pasar al siguiente.
2. `REVERSADO` no se imputa.
3. Mínimo = pendiente de los conceptos 1 a 4; total = 1 a 5.
4. `EN_MORA` cuando termina el día límite en Colombia y el mínimo es > 0; se sale
   de mora en el instante en que el mínimo llega a 0.
5. Cupo = cupo total − capital pendiente; 0 si está en mora o no está ACTIVA.
6. Monto entero, mínimo 10.000; si el total es menor a 10.000, solo se puede
   pagar ese total; nunca se supera el total.
7. BLOQUEADA y CANCELADA reciben pagos; COBRO_JURIDICO no.
8. Tarjeta y cuenta solo salen con sus últimos 4 dígitos; no se guardan completas
   en la base ni en logs.

## Concurrencia, idempotencia y tolerancia

- **Reserva en dos transacciones cortas:** TX1 valida y crea un pago `PENDIENTE`
  con lock de la tarjeta; el core simulado se llama **fuera** de la transacción;
  TX2 confirma `APLICADO` o `RECHAZADO`. Ninguna conexión R2DBC se retiene
  durante los 300 ms / 3 s del core.
- **Dos sumas:** la deuda visible solo cuenta `APLICADO`; la validación de
  capacidad cuenta `APLICADO + PENDIENTE`. Así nunca hay saldo a favor.
- **Idempotencia:** `Idempotency-Key` opcional, índice único parcial
  `(tarjeta_id, idempotency_key)` y hash del payload. El front genera la clave
  por intención y la reutiliza en el reintento manual; **no reintenta solo**.
- **Lease:** las reservas vencen a los 60 s; la validación ignora las vencidas y
  un job las deja en `RECHAZADO`. Un timeout interno de 6 s queda por debajo de
  los 8 s de la pasarela.

## Estructura

```text
back/
  applications/app-service          arranque, configuración, schema.sql, data.sql
  domain/model                      Tarjeta, Pago, Pendiente, Imputación, política
  domain/usecase                    consultar estado, registrar pago
  infrastructure/entry-points       routers, handlers, DTOs, validación, errores
  infrastructure/driven-adapters    R2DBC PostgreSQL y core de depósitos simulado
front/
  src/app/core                      modelos, sesión, moneda, servicio HTTP
  src/app/features/pagar-tarjeta    pantalla, formulario y pruebas
scripts/perf.js                     prueba de carga con k6
docker-compose.yml
Makefile
```

## Rendimiento

Con el core a 3 s y 50 pagos en curso:

```bash
make reset
CORE_DELAY_MS=3000 DB_POOL_MAX_SIZE=20 docker compose up -d --build back
docker run --rm --network host -v "$PWD/scripts:/scripts" \
  grafana/k6 run /scripts/perf.js
```

El script mide `GET /v1/tarjetas/TC-118204/estado` con 50 VUs durante 2 minutos
mientras 50 pagos de 10.000 se ejecutan en paralelo; el umbral es `p(95) < 150 ms`.

Resultado de la última corrida (host de 8 vCPU / 30 GB, backend en Docker,
core a 3 s):

| Métrica | Resultado |
|---|---|
| GET concurrentes | 50 VUs durante 2 min |
| GET completados | 53.315 |
| GET fallidos | 0 |
| **p95 del GET** | **40,87 ms** (umbral 150 ms) |
| p90 / mediana del GET | 29,04 ms / 5 ms |
| Pagos en paralelo | 50 de 10.000 = 500.000, dentro de la deuda |
| Pagos exitosos | **50/50 con 201** |
| Duración de los 50 pagos | 4,4 s (máximo 4,41 s, por debajo de 8 s) |
| p95 total | 41,09 ms |

La prueba confirma que el `GET` no compite con las conexiones retenidas por los
pagos: mientras 50 pagos esperan al core, el `GET` mantiene un p95 de ~41 ms.

## Accesibilidad

- Formulario con labels, `aria-describedby`, `aria-invalid`, resumen de error con
  `role="alert"` y foco, resultados con `aria-live`, foco visible, objetivos de
  44 px y contraste.
- `npm run a11y` ejecuta axe-core sobre la pantalla completa. jsdom no calcula
  contraste real: esa regla se desactiva y el contraste se revisa manualmente.

## Documentos

- [`DECISIONES.md`](DECISIONES.md)
- [`INCIDENTE.md`](INCIDENTE.md)
- [`RIESGOS.md`](RIESGOS.md)
- [`GUIA-EXTENSION.md`](GUIA-EXTENSION.md)

## Fuera de alcance

No hay autenticación real, administración de tarjetas/cuentas, despliegue en
nube, pagos programados implementados (solo la guía de extensión) ni endpoints o
entidades adicionales. El core de depósitos es un simulador interno con demora
configurable.
