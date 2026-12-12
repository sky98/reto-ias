# Registro de decisiones — DS-FS-20261210-kevw

Inicio: 2026-12-11 21:55 (aprox.) · Fin de la Parte 1: 2026-12-11 23:52 · Fin: 2026-12-12 00:08

> **Nota sobre las horas:** esta es la sesión real de preparación del repositorio,
> no un ensayo cronometrado de 120 min. El inicio es aproximado (primera
> actividad registrada de la sesión; los repositorios ya se estaban revisando a
> las 22:37). Los commits van de las 23:05 a las 00:07. Para la entrega
> cronometrada se debe hacer un ensayo de 120 min y reemplazar estas horas por
> las del ensayo.

## Supuestos

| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | El instante de los datos es `2026-12-16T15:00:00Z`; el reloj por defecto está fijo ahí | El enunciado dice que los ejemplos corresponden a ese instante; el reloj real del host puede estar antes del 15-dic y cambiaría la situación | Con `RELOJ_MODO=sistema` la API usa la hora real; los ejemplos dejarían de ser deterministas |
| S-02 | El día de corte termina a las `2026-12-01T05:00:00Z` (30-nov 24:00 en Colombia) | UTC−5 sin horario de verano | Si el corte se interpretara en UTC, el pago de las 03:20Z se imputaría dos veces y el mínimo daría 189.720 en vez de 489.720 |
| S-03 | Las cuentas son un catálogo en memoria; no son una tercera entidad | El reto pide 2 entidades y el core es simulado; las cuentas vienen de la sesión | En producción serían un agregado/servicio del core y el pago guardaría un token, no la cuenta |
| S-04 | `recibidoEn` de un pago nuevo es el instante de **confirmación** (`APLICADO`), no el de la reserva | Una reserva no es un pago; el lock de la tarjeta serializa las confirmaciones y mantiene el orden de imputación | Si se exigiera el instante de la solicitud, habría que recalcular las imputaciones cuando una reserva anterior confirme después |
| S-05 | `Idempotency-Key` es una extensión opcional del contrato | El contrato no la define, pero el incidente exige idempotencia; sin el header el endpoint sigue funcionando | Si el evaluador prohíbe extensiones, se puede quitar el header y mantener el no-auto-retry; se pierde la protección ante reintentos manuales |
| S-06 | 409 (`PAGO_EN_PROCESO`, `IDEMPOTENCY_CONFLICT`) y 503 (`CORE_NO_DISPONIBLE`) son extensiones | El contrato no define esos casos; son necesarios para el estado `PENDIENTE` y el timeout | Si solo se admiten los códigos del contrato, habría que mapearlos a 422/500 y documentar la pérdida de semántica |
| S-07 | El detalle de `PAGO_EXCEDE_DEUDA` muestra el total visible; si hay una reserva en curso, el rechazo puede ocurrir aunque el total visible alcance | Es el valor que el cliente ve en el GET; una reserva vive pocos segundos | Se podría añadir `detalle.montoMaximo` con el disponible (APLICADO + PENDIENTE) |
| S-08 | Un pago rechazado por fondos se conserva como `RECHAZADO` y la misma clave devuelve el rechazo | Trazabilidad y consistencia de idempotencia | Si se borrara, un reintento podría crear un segundo débito |
| S-09 | La deuda en cero no admite pago: `PAGO_EXCEDE_DEUDA` con detalle 0 | No hay monto válido y el contrato prohíbe saldo a favor | Si se quisiera permitir, habría que definir otro código |
| S-10 | Los 300 históricos son anteriores al corte y no afectan el pendiente | Los valores al corte ya los incluyen | Si se imputaran, la deuda quedaría negativa |

## Decisiones

### D-01 Stack y versión del scaffold
- **Tema:** stack | arquitectura
- **Contexto:** el reto exige Java 17+, Spring Boot 3, WebFlux de punta a punta y
  Angular 17+; no impone versión menor ni base de datos.
- **Alternativas:** (a) proyecto Spring Boot manual de un solo módulo; (b) scaffold
  Bancolombia 3.24.0 con Boot 3.5.4 y Java 21; (c) scaffold 4.7.4 de `banco-ias`
  con Boot 4.1.1.
- **Decisión:** (b) scaffold 3.24.0, Boot 3.5.4, Java 21.
- **Por qué:** cumple “Spring Boot 3”; el 4.1.1 de `banco-ias` viola la restricción.
  El scaffold aporta módulos, endpoints funcionales, R2DBC y ArchUnit.
- **Consecuencias:** más módulos que un proyecto mínimo; se recorta para el alcance.
- **Dónde se ve:** `back/build.gradle`, `back/settings.gradle`, `back/gradle.properties`.

### D-02 Recorte del scaffold
- **Tema:** arquitectura
- **Contexto:** el corte tiene 2 endpoints y 2 entidades; el scaffold completo trae
  JWT, SQS, RabbitMQ, métricas y seguridad que no se usan.
- **Alternativas:** scaffold completo; scaffold recortado; proyecto manual.
- **Decisión:** 5 módulos: `model`, `usecase`, `app-service`, `reactive-web`,
  `r2dbc-postgresql`, más `core-depositos` como adaptador simulado.
- **Por qué:** conserva límites y testeabilidad sin arrastrar dependencias.
- **Consecuencias:** se elimina seguridad real (el reto la simula con header).
- **Dónde se ve:** `back/settings.gradle`, módulos sin JWT/SQS/RabbitMQ.

### D-03 Persistencia: PostgreSQL 16 + R2DBC
- **Tema:** datos | arquitectura
- **Contexto:** el reto permite cualquier BD coherente con el modelo reactivo; se
  necesita transacción local, índice único y SQL condicional.
- **Alternativas:** MySQL (como los repos de `solicitud`/`autenticación`); H2;
  MongoDB; PostgreSQL.
- **Decisión:** PostgreSQL 16 con `DatabaseClient` y `TransactionalOperator`.
- **Por qué:** `UPDATE ... RETURNING`, `UNIQUE` parcial, `FOR UPDATE` y Testcontainers
  encajan; es el mismo motor que usa `banco-ias`.
- **Consecuencias:** SQL explícito y mapeo manual; no hay ORM.
- **Dónde se ve:** `schema.sql`, `PagoR2dbcAdapter`, `docker-compose.yml`.

### D-04 Dos entidades y catálogo de cuentas
- **Tema:** datos | dominio
- **Contexto:** el reto pide Tarjeta y Pago; la sesión entrega cuentas.
- **Alternativas:** tabla `cuenta`; catálogo en memoria; cuenta embebida en el pago.
- **Decisión:** `tarjeta` y `pago` en BD; cuentas en `CuentaCatalogo` en memoria.
- **Por qué:** respeta “2 entidades” y el core simulado; la cuenta solo se usa para
  autorizar y debitar.
- **Consecuencias:** en producción las cuentas vendrían de otro servicio.
- **Dónde se ve:** `CuentaCatalogo`, `schema.sql`.

### D-05 Corte y día Colombia
- **Tema:** dominio
- **Contexto:** el pago del `2026-12-01T03:20:00Z` es del 30-nov 22:20 en Colombia y
  ya está incluido en los valores al corte; si se imputa otra vez, el mínimo baja
  de 489.720 a 189.720.
- **Alternativas:** comparar fechas en UTC; usar `America/Bogota`.
- **Decisión:** `PoliticaDePago.finDiaColombia` con `ZoneId.of("America/Bogota")` y
  filtro `recibidoEn >= fin del día de corte`.
- **Por qué:** reproduce exactamente el ejemplo del contrato.
- **Consecuencias:** todo cálculo de mora y corte usa el calendario colombiano.
- **Dónde se ve:** `PoliticaDePago`, `PoliticaDePagoTest`.

### D-06 Imputación, mínimo, total y situación
- **Tema:** dominio
- **Contexto:** 29 reclamos por formato y 26 por mora injusta.
- **Alternativas:** aplicar pagos a capital primero; prorratear; usar el mínimo del
  estado de cuenta sin recalcular.
- **Decisión:** orden 1→5, mínimo 1–4, total 1–5, REVERSADO excluido, mora cuando
  termina el día límite en Colombia, salida inmediata al llegar el mínimo a 0.
- **Por qué:** es la definición del glosario y cierra los mecanismos de los reclamos.
- **Consecuencias:** cada GET reconstruye el pendiente desde los pagos aplicados.
- **Dónde se ve:** `PoliticaDePago`, pruebas de dominio y de contrato.

### D-07 Concurrencia: reserva en dos transacciones cortas
- **Tema:** patrón | rendimiento
- **Contexto:** dos pagos simultáneos pueden superar la deuda; el core tarda 300 ms
  (3 s en pico) y no se debe retener la conexión R2DBC durante la espera.
- **Alternativas:** (a) core dentro de la transacción (v3, causa del incidente);
  (b) lock + revalidación después del core con compensación; (c) reserva
  `PENDIENTE` + core fuera + confirmación; (d) asíncrono 202.
- **Decisión:** (c). TX1 corta con lock de la tarjeta y `PENDIENTE`; core fuera;
  TX2 confirma `APLICADO`/`RECHAZADO`.
- **Por qué:** evita saldo a favor y no retiene conexión; no necesita revertir un
  débito ya aprobado en el camino feliz.
- **Consecuencias:** estado interno `PENDIENTE`, reservas huérfanas y limpieza;
  `GET` muestra solo `APLICADO`.
- **Dónde se ve:** `RegistrarPagoUseCase`, `PagoR2dbcAdapter`, test
  `dosPagosGrandesSimultaneosNoDejanSaldoAFavor`.

### D-08 Idempotencia
- **Tema:** patrón | seguridad
- **Contexto:** el frontal 3.1 reintentaba un POST no idempotente tras un 504 y
  produjo 1.611 débitos duplicados.
- **Alternativas:** Redis/Bloom; `requestReference` en el body; header
  `Idempotency-Key` + unique + hash; no hacer nada.
- **Decisión:** header opcional, índice único parcial `(tarjeta_id, idempotency_key)`,
  hash SHA-256 del payload y replay/conflicto.
- **Por qué:** la base es la fuente de verdad, funciona entre instancias y no agrega
  dependencias; Redis no se justifica y no estaba en `banco-ias`.
- **Consecuencias:** replay devuelve 201 con el mismo pago (no 200); una clave
  `PENDIENTE` devuelve 409; el front no reintenta solo.
- **Dónde se ve:** `schema.sql`, `PagoR2dbcAdapter`, `PagoApiService`, prueba de
  idempotencia.

### D-09 Timeout, lease y reservas huérfanas
- **Tema:** rendimiento | operación
- **Contexto:** la pasarela corta a 8 s; el core puede tardar 3 s; un proceso puede
  caer después de reservar.
- **Alternativas:** transacción abierta 4 s y rollback; timeout + compensación;
  lease con expiración + job; sin protección.
- **Decisión:** timeout interno 6 s; lease de 60 s (`expira_en`); la validación
  ignora reservas vencidas; job cada 30 s las marca `RECHAZADO`; en la simulación
  un timeout se compensa como `RECHAZADO`; en producción sería `INCIERTO` +
  reconciliación.
- **Por qué:** el rollback no deshace el débito y la transacción abierta reproduce
  el incidente; el lease cubre la caída del proceso.
- **Consecuencias:** estado `INCIERTO` y reconciliación quedan como deuda para
  producción.
- **Dónde se ve:** `ConfiguracionPago`, `LimpiezaReservasJob`, `PagoR2dbcAdapter`.

### D-10 Errores centralizados en el entry point
- **Tema:** patrón | diseño
- **Contexto:** el contrato exige 400, 403 y 422 con `campos[]` y `detalle`; el
  `GlobalExceptionHandler` de `solicitud` mapea todo a 400.
- **Alternativas:** try/catch por handler; `@ControllerAdvice`; filtro del router;
  `ErrorWebExceptionHandler` global.
- **Decisión:** `ErrorNegocio` en dominio + `ApiExceptionHandler` centralizado
  aplicado con el filtro del router; mapa exhaustivo código→HTTP.
- **Por qué:** los handlers y casos de uso no construyen HTTP; se evita el error
  genérico 400; el 404 no hace parte del contrato.
- **Consecuencias:** si se agrega un código sin mapear, el `switch` no compila;
  un 404 fuera del contrato usaría el handler por defecto.
- **Dónde se ve:** `ApiExceptionHandler`, `RouterRest`, `ErrorNegocio`.

### D-11 Datos sensibles
- **Tema:** seguridad
- **Contexto:** tarjeta y cuenta solo deben salir con últimos 4 y no quedar
  completas en registros.
- **Alternativas:** guardar el número completo; guardar últimos 4 + hash.
- **Decisión:** `tarjeta.numero_ultimos4/hash`, `pago.cuenta_origen_ultimos4/hash`;
  respuestas `XXXXXXXXXXXX8821` / `XXXXXXX9908`; logs sin PAN/cuenta.
- **Por qué:** reduce el dato sensible persistido y permite auditoría por hash.
- **Consecuencias:** el núcleo real necesitaría el número completo; aquí se toma del
  request/sesión en memoria.
- **Dónde se ve:** `schema.sql`, `PagoMapper`, `Hash`.

### D-12 Reloj fijo al snapshot
- **Tema:** pruebas | operación
- **Contexto:** el contrato muestra `EN_MORA` al 16-dic 15:00Z; el host puede estar
  antes del 15-dic.
- **Alternativas:** reloj del sistema; reloj fijo configurable; inyectar `Clock` en
  pruebas.
- **Decisión:** `RelojPort` con modo `fijo` (por defecto `2026-12-16T15:00:00Z`) y
  `sistema`.
- **Por qué:** hace reproducibles los ejemplos y las pruebas sin cambiar la regla.
- **Consecuencias:** en producción se usa `sistema`; el lease no avanza con reloj
  fijo, pero la simulación confirma en milisegundos.
- **Dónde se ve:** `RelojSistema`, `application.yaml`, pruebas.

### D-13 IDs de pago
- **Tema:** datos
- **Contexto:** el ejemplo usa `PG-2026-0083001`.
- **Alternativas:** UUID; secuencia con prefijo; identidad autogenerada.
- **Decisión:** secuencia `pago_id_seq` + formato `PG-2026-%07d`.
- **Por qué:** respeta el contrato y es legible.
- **Consecuencias:** el seed usa IDs dados y la secuencia arranca en 83001.
- **Dónde se ve:** `schema.sql`, `PagoR2dbcAdapter`.

### D-14 Seed y 300 históricos
- **Tema:** datos | pruebas
- **Contexto:** el reto pide cargar los datos al iniciar y 300 pagos históricos
  generados por script.
- **Alternativas:** `data.sql`; generador Java; archivo CSV.
- **Decisión:** `schema.sql` + `data.sql` idempotentes; los 300 con
  `generate_series(1,300)` y fechas deterministas anteriores al corte.
- **Por qué:** un solo comando, reproducible, sin depender de un script externo.
- **Consecuencias:** los históricos no afectan el pendiente; sirven de volumen.
- **Dónde se ve:** `data.sql`.

### D-15 Pruebas del backend
- **Tema:** pruebas
- **Contexto:** se necesita un comando y cubrir contrato, concurrencia,
  idempotencia y arquitectura.
- **Alternativas:** Testcontainers; PostgreSQL de Compose; H2.
- **Decisión:** 9 unitarias de dominio, 16 de integración con WebTestClient contra
  el PostgreSQL de Compose, 6 de ArchUnit; `make test-back`.
- **Por qué:** Testcontainers 1.21.x no negocia con el Docker 29 local (API 1.32 vs
  1.40); Compose es el mismo motor real y mantiene el comando único.
- **Consecuencias:** las pruebas requieren Docker/Compose; no se ejecutan en un
  entorno sin contenedores.
- **Dónde se ve:** `PagoApiIntegrationTest`, `PoliticaDePagoTest`, `Makefile`.

### D-16 Frontend Angular 22
- **Tema:** stack | diseño
- **Contexto:** el reto exige Angular 17+ con TypeScript y RxJS; hay que mostrar
  tarjeta, formulario, errores, imputación y estado.
- **Alternativas:** Angular 20 LTS; Angular 22; plantilla de `banco-ias`.
- **Decisión:** Angular 22 standalone, signals, reactive forms, Vitest, Node 26
  (soportado por los `engines` de Angular 22).
- **Por qué:** es la versión probada en `banco-ias` y la instalada en el host; no
  se requiere Angular Material para una sola pantalla.
- **Consecuencias:** Angular 22 es muy nuevo; se fija en `package.json`.
- **Dónde se ve:** `front/package.json`, `pagar-tarjeta.page.ts`.

### D-17 Formato de dinero y no-auto-retry
- **Tema:** diseño | seguridad
- **Contexto:** 29 reclamos por `1.250.000` y el incidente por reintentos.
- **Alternativas:** `input type=number`; texto con formato es-CO y parseo explícito.
- **Decisión:** input de texto con puntos de miles, parseo a entero, validación en
  cliente y servidor; el botón se bloquea mientras envía; no hay reintento
  automático; la clave de idempotencia vive en memoria y se reutiliza en el
  reintento manual.
- **Por qué:** evita la ambigüedad de locale y la duplicación del incidente.
- **Consecuencias:** la clave se pierde al recargar la página; es aceptable.
- **Dónde se ve:** `pagar-tarjeta.page.ts`, `moneda.ts`, pruebas.

### D-18 Accesibilidad
- **Tema:** pruebas | diseño
- **Contexto:** WCAG 2.2 AA y una revisión automática.
- **Alternativas:** solo revisión manual; axe en jsdom; Playwright + axe.
- **Decisión:** axe-core en Vitest/jsdom sobre la app completa, con
  `color-contrast` desactivado (jsdom no calcula layout), más checklist manual.
- **Por qué:** es liviano, corre en `npm test` y detecta labels, roles, nombres y
  estructura; el contraste se revisa aparte.
- **Consecuencias:** no reemplaza una auditoría con navegador real.
- **Dónde se ve:** `a11y.spec.ts`, `npm run a11y`.

### D-19 Rendimiento
- **Tema:** rendimiento | pruebas
- **Contexto:** p95 ≤ 150 ms con 50 GET y 50 pagos en curso, core a 3 s.
- **Alternativas:** JMeter; Gatling; k6; medición manual.
- **Decisión:** k6, 50 VUs de GET durante 2 min y 50 pagos de 10.000 en paralelo;
  `CORE_DELAY_MS=3000`; umbral `p(95) < 150 ms`.
- **Por qué:** es scriptable, liviano y mide percentiles; 50 × 10.000 = 500.000 no
  supera la deuda.
- **Consecuencias:** los pagos son una sola iteración por VU para no exceder la
  deuda; el GET sigue 2 min.
- **Resultado (2026-12-12, host 8 vCPU / 30 GB, backend en Docker, core 3 s):**
  53.315 GET, 0 fallidos, p95 **40,87 ms** (umbral 150 ms), p90 29,04 ms,
  mediana 5 ms; 50/50 pagos con 201 en 4,4 s (máximo 4,41 s).
- **Dónde se ve:** `scripts/perf.js`, README.

### D-20 Monorepo y un comando
- **Tema:** operación | proceso
- **Contexto:** el reto pide un repositorio Git con comandos de instalación,
  ejecución y prueba.
- **Alternativas:** dos repos; monorepo; scripts sueltos.
- **Decisión:** monorepo `back/` + `front/`, `docker-compose.yml` y `Makefile`.
- **Por qué:** `make up`, `make test`, `make reset` son un solo comando y el
  evaluador ve todo junto.
- **Consecuencias:** el build de Docker es más pesado la primera vez.
- **Dónde se ve:** `docker-compose.yml`, `Makefile`.

### D-21 Lo que decidí no hacer
- **Tema:** proceso
- **Contexto:** 120 minutos y alcance acotado.
- **Decisiones:** no Redis; no JWT real; no RabbitMQ; no Testcontainers por la
  incompatibilidad local; no pagos programados implementados (solo guía); no
  endpoints de listado/sesión; no Material; no despliegue en nube.
- **Por qué:** cada uno agrega superficie sin mejorar el corte evaluado.
- **Consecuencias:** quedan documentados como extensiones o deuda.

## Lo que dejé fuera y por qué

- Autenticación real y autorización por roles: el reto simula `X-Cliente-Id`.
- Administración de tarjetas/cuentas: los datos son semilla/sesión.
- Pago programado: el enunciado pide la guía, no la implementación.
- Reconciliación con el core real y estado `INCIERTO`: el core es simulado.
- Rate limiting y mTLS: no forman parte del alcance; se registran en RIESGOS.
- Pruebas E2E con navegador real y Playwright: axe en jsdom cubre lo automatizable
  del componente; el contraste se revisa manualmente.

## Si tuviera más tiempo

- Añadir `INCIERTO` + job de reconciliación con el core por `operationId`.
- Añadir una proyección `tarjeta_saldo` para que el GET sea O(1) y probar 10k
  tarjetas.
- Añadir Testcontainers cuando el entorno tenga Docker API ≥ 1.40.
- Añadir Playwright + axe en Chromium/Firefox para el contraste real.
- Añadir prueba de carga continua y perfil de memoria.
- Añadir idempotencia también para el GET (ETag/caché) y rate limiting.
