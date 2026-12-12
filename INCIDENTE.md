# Incidente del 15 de diciembre de 2026

## Resumen

El portal dejó de mostrar tarjetas entre las 19:00 y las 21:00 (hora Colombia) y
se debitaron dos veces 1.611 pagos. Son **dos fallas acopladas**, en capas
distintas:

1. **Servidor / persistencia:** la transacción de pago retenía una conexión R2DBC
   durante la llamada al core (hasta 10 s). Con 30 conexiones, la capacidad era
   ~10 req/s frente a 23 req/s de demanda; el pool se agotó y el `GET` —que
   compartía pool— también dio 504.
2. **Cliente / frontal web:** el frontal 3.1 reintentaba automáticamente un
   `POST` no idempotente tras un 504 o error de red. La pasarela cortaba a los
   8 s aunque el servidor siguiera procesando; cada reintento creaba un pago
   nuevo.

La causa del **apagón** está en el servidor; la causa de los **débitos
duplicados** está en el reintento del cliente sin idempotencia. Las dos deben
corregirse.

## Cronología (UTC)

| Hora | Hecho |
|---|---|
| 23:40:12 | Despliegue del frontal 3.1.4, solo estilos del menú (01). |
| 23:55:00 | 410 pagos/min, p95 420 ms, pool 6/30, pendientes 0 (02). |
| 00:00:00 | Inicia la nómina de quincena: 1.180 lotes (03). |
| 00:05:00 | 1.120 pagos/min, p95 2.050 ms, **pool 30/30**, pendientes 9 (04). |
| 00:05:30 | Débito del core p95 2.700 ms en web y oficinas (05). |
| 00:09:41 | Pool 30/30, pendientes 58 (06). |
| 00:09:49 | `POST /v3/pagos` termina en **504 a los 8.000 ms** (07). |
| 00:09:49 | El frontal reintenta: intento **2/3** (08). |
| 00:09:52 | El reintento responde 201 con pago `PG-2026-7930112` (09). |
| 00:10:03 | `GET /v3/tarjetas/.../estado` también da **504** (10). |
| 00:12:00 | CPU de BD 28 %, espera de bloqueos p95 35 ms (11). |
| 00:14:10 | Otro `POST` de la misma tarjeta: `PG-2026-7930547`, 20.560 ms, aprobado (12). |
| 00:15:00 | 140 llamadas de soporte: «no carga mi tarjeta» y «me cobraron dos veces» (13). |
| 00:20:00 | Revierten el frontal a 3.1.3 (14). |
| 00:24:18 | Pool 30/30, pendientes 171 (15). |
| 00:25:00 | Oficinas: 1.020 pagos, p95 2.800 ms, **0 errores** (16). |
| 00:30:00 | Emergencia: pool 30→60 y timeout 8 s→15 s (17). |
| 00:36:40 | Pool 60/60, pendientes 236 (18). |
| 00:37:12 | `POST` con **504 a los 15.000 ms** (19). |
| 00:40:00 | 3.410 pagos/min, **reintentos web 61 %**, p95 14.200 ms (20). |
| 00:45:00 | **Duplicados web 1.204; oficinas 0** (21). |
| 00:50:00 | Desactivan el reintento automático del frontal (22). |
| 00:58:00 | 1.390 pagos/min, reintentos 0 %, p95 3.150 ms, pool 60/60, pendientes 14 (23). |
| 01:05:00 | Hotfix 3.1.5: débito al core **fuera de la transacción**; la fila de la tarjeta se bloquea solo para registrar el pago (24). |
| 01:10:00 | 1.410 pagos/min, p95 2.980 ms, pool **5/60**, pendientes 0 (25). |
| 01:12:00 | Débito core p95 2.650 ms; nómina 58 % (26). |
| 01:30:00 | 2.380 llamadas; **1.611 duplicados por reversar; 940 tarjetas con saldo a favor** (27). |
| 02:35:00 | Fin de la nómina (28). |
| 02:45:00 | Servicio estable; pool 60→30 (30). |

## Hipótesis descartadas

| Hipótesis | Veredicto | Evidencia |
|---|---|---|
| El despliegue 3.1.4 rompió el portal | **No.** Solo cambiaba estilos del menú; revertir a 3.1.3 no detuvo los duplicados | 01, 14, 21–23 |
| La base de datos estaba saturada | **No.** CPU 28 % y espera de bloqueos p95 35 ms; el cuello era el pool de conexiones | 11 |
| El pool era pequeño | **No como causa raíz.** Subirlo a 60 mantuvo 60/60, pendientes 236 y 504 a los 15 s | 17–19 |
| El core de depósitos fallaba | **No.** Oficinas, con la misma latencia del core, tuvieron 0 errores y 0 duplicados; el core no distingue canal | 05, 16, 26 |
| El timeout de 8 s era la causa | **Agravante, no causa.** Con 15 s siguió el 504 y empeoró la retención | 17, 19 |
| La nómina de quincena era la causa | **Detonante de carga, no causa.** Sin reintentos y con el hotfix, el mismo core y la misma nómina funcionaron | 03, 23–26, 28 |
| Los pagos duplicados venían del core | **No.** El core debitó lo que recibió; los duplicados son web=1.204 y oficinas=0 | 21 |

## La prueba causal

- Al **desactivar los reintentos** (22), los duplicados dejan de crecer, el pool
  baja y el p95 cae (23).
- Al **sacar el débito de la transacción** (24), el pool pasa de 60/60 a 5/60 y
  desaparecen los pendientes (25).

Son dos correcciones para dos causas distintas. Ni el despliegue ni el tamaño del
pool ni el core explican el resultado.

## Capacidad: por qué el pool era el cuello

Con 30 conexiones y una conexión retenida durante la espera al core:

| Retención | Capacidad teórica | Demanda del pico |
|---|---|---|
| 3 s | 30 / 3 = **10 req/s = 600/min** | 1.400/min = 23 req/s |
| 5 s | 6 req/s = 360/min | 1.400/min |
| 10 s (peor caso) | 3 req/s = 180/min | 1.400/min |

La demanda era más del doble de la capacidad; el backlog crecía y el `GET`, que
usaba el mismo pool, quedaba detrás de los pagos. Al retirar la conexión durante
el core, la transacción pasa a milisegundos y la capacidad deja de ser el
problema.

## Causa raíz y capa

### Causa 1 — Disponibilidad (servidor, capa de persistencia)

`POST /v3/pagos` abría una transacción, bloqueaba la fila de la tarjeta y
**retenía la conexión R2DBC** mientras esperaba al core (hasta 10 s). El `GET`
compartía el pool de 30 conexiones. La pasarela cortaba a 8 s, menos que el peor
caso del core bajo nómina (3 s) más la cola. Resultado: 504, portal sin tarjetas
y pagos que seguían procesándose del lado del servidor.

### Causa 2 — Duplicados (cliente, capa de reintentos y contrato)

El frontal 3.1 reintentaba automáticamente hasta 2 veces un `POST` **no
idempotente**. Un 504 no significa “no se aplicó”: significa “no sé”. El servidor
seguía procesando, el reintento entraba como un pago nuevo y el core debitaba
otra vez. Sin clave de idempotencia ni restricción única, nada impedía el
duplicado. Los 940 saldos a favor son la consecuencia de no validar el sobrepago.

## Corrección inmediata (lo que ya se hizo)

1. Desactivar el reintento automático del frontal (22).
2. Sacar el débito al core de la transacción y bloquear la tarjeta solo para
   registrar el pago (24).
3. Bajar el pool de 60 a 30 cuando la carga se normalizó (30).
4. Reversar los 1.611 débitos duplicados y regularizar las 940 tarjetas con
   saldo a favor (27, pendiente operativo).
5. Comunicar a soporte y a los clientes afectados.

## Corrección permanente

- **Idempotencia real:** clave única por intención, índice único y hash del
  payload; replay del resultado original; conflicto si la clave llega con otros
  datos.
- **Transacciones cortas:** ninguna conexión de BD retenida durante una llamada
  remota. El core se llama fuera de la transacción.
- **Reserva y confirmación:** apartar capacidad antes del débito y confirmar
  después; nunca saldo a favor bajo concurrencia.
- **Presupuesto de timeouts:** pasarela 8 s > timeout interno 6 s > core p95 3 s.
- **Sin reintentos automáticos de comandos:** los `GET` se pueden reintentar; un
  débito no, salvo con la misma clave de idempotencia.
- **Backpressure y límites:** rechazar o encolar con 429/503 cuando la cola
  crezca; no ampliar el pool como única medida.
- **Pool separado o presupuesto de conexiones:** el camino de lectura no debe
  competir con operaciones que esperan un tercero.
- **Validación de sobrepago:** `PAGO_EXCEDE_DEUDA` bajo lock/reserva.
- **Observabilidad:** métricas de pool, p95 por endpoint, pagos duplicados por
  tarjeta/valor/ventana, reintentos y cola.
- **Prueba de carga** al pico de 1.400/min y con el core a 3 s.
- **Reconciliación:** un pago con timeout no se asume rechazado; se consulta al
  core por su identificador.
- **Job de conciliación** de pagos `PENDIENTE`/`INCIERTO` y de duplicados.

## Cómo lo evita el corte

| Medida en el corte | Falla que ataca |
|---|---|
| Reserva en TX1 + core fuera + confirmación en TX2 | Retención de conexión y agotamiento del pool |
| `GET` sin core y con índice `(tarjeta_id, estado, recibido_en)` | Portal sin tarjetas por el pool compartido |
| `Idempotency-Key` + índice único + hash | Reintentos que crean un segundo pago |
| Frontend sin reintento automático y con la misma clave en el reintento manual | El bug del frontal 3.1 |
| Validación de monto contra el total, bajo lock | Saldos a favor |
| Timeout interno 6 s < pasarela 8 s | 504 con procesamiento posterior |
| Reserva con lease y limpieza | Procesos caídos y reservas huérfanas |
| Pruebas de concurrencia e idempotencia | Regresión del incidente |
| Prueba de carga k6 con 50 pagos y core a 3 s | Regresión de rendimiento |

## Lo que el corte no resuelve

- La reversión de los 1.611 débitos y los 940 saldos a favor es una operación de
  conciliación de datos, no del flujo nuevo.
- La reconciliación con un core real (timeout = desconocido) queda documentada
  como deuda; el core del reto es determinista y confirma en 300 ms o 3 s.
- La autenticación real y el rate limiting están fuera del alcance.
