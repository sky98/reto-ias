# Guía de extensión: pago programado

Esta guía permite que un desarrollador junior agregue el **pago programado** al
corte sin ayuda. El cliente programa el pago mínimo o el total para la fecha
límite y el banco lo ejecuta ese día, en la API y en la pantalla.

> El corte actual tiene 2 entidades (`Tarjeta`, `Pago`). Esta extensión agrega
> una tercera entidad, `PagoProgramado`. Es una extensión explícita: no forma
> parte del alcance obligatorio del corte.

## 1. Qué existe y qué se reutiliza

- `RegistrarPagoUseCase` ya hace la reserva, llama al core y confirma. El pago
  programado **no debe duplicar esa lógica**: debe ejecutarla en la fecha.
- `PoliticaDePago` calcula el mínimo y el total al instante; el programado debe
  recalcularlos **el día de la ejecución**, no al momento de programar.
- `Idempotency-Key` + índice único ya protegen de duplicados; el programado usa
  una clave determinista.
- `RelojPort` y `America/Bogota` ya resuelven el calendario colombiano.
- La pantalla ya tiene el flujo de pago; se agrega la opción de programar.

## 2. Modelo de dominio

Nueva entidad `PagoProgramado`:

```text
id                 PGPROG-2026-000001
tarjetaId          TC-118204
clienteId          P-3017
cuentaOrigenHash   hash de la cuenta (últimos 4 para mostrar)
tipo               MINIMO | TOTAL
fechaEjecucion     fecha límite (día Colombia)
estado             PROGRAMADO | EJECUTANDO | EJECUTADO | FALLIDO | CANCELADO
idempotencyKey     programado-{id}-{fecha}
pagoId             pago creado cuando se ejecuta
motivo             FONDOS_INSUFICIENTES | TARJETA_EN_COBRO_JURIDICO | ...
creadoEn / ejecutadoEn / actualizadoEn
version            para concurrencia optimista (opcional)
```

Reglas:

1. Solo se programa para tarjetas del cliente y con estado ACTIVA, BLOQUEADA o
   CANCELADA; COBRO_JURIDICO no.
2. `tipo = MINIMO` ejecuta el `pagoMinimoPendiente` del día; `tipo = TOTAL`
   ejecuta el `pagoTotalPendiente` del día.
3. Si el total es menor a 10.000, el monto debe ser exactamente ese total, igual
   que en el pago normal.
4. La fecha de ejecución no puede ser anterior a hoy (Colombia).
5. Un programado por tarjeta y fecha; si ya existe uno vigente, se rechaza o se
   reemplaza según la decisión de producto. Para el ejercicio, rechazar con 409.
6. Cancelar solo si está `PROGRAMADO`.
7. Si al ejecutar no hay fondos, el programado pasa a `FALLIDO` con motivo y se
   notifica; no se reintenta automáticamente salvo que se defina una política.
8. Si la tarjeta entra en COBRO_JURIDICO antes de la fecha, el programado pasa a
   `CANCELADO`/`FALLIDO` y no se ejecuta.

## 3. Base de datos

```sql
CREATE TABLE pago_programado (
    id                  VARCHAR(30) PRIMARY KEY,
    tarjeta_id          VARCHAR(20) NOT NULL REFERENCES tarjeta(id),
    cliente_id          VARCHAR(20) NOT NULL,
    cuenta_origen_ultimos4 CHAR(4) NOT NULL,
    cuenta_origen_hash  CHAR(64) NOT NULL,
    tipo                VARCHAR(10) NOT NULL CHECK (tipo IN ('MINIMO','TOTAL')),
    fecha_ejecucion     DATE NOT NULL,
    estado              VARCHAR(20) NOT NULL,
    idempotency_key     VARCHAR(80) NOT NULL UNIQUE,
    pago_id             VARCHAR(20),
    motivo              VARCHAR(60),
    creado_en           TIMESTAMPTZ NOT NULL,
    ejecutado_en        TIMESTAMPTZ,
    version             BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX ix_pago_programado_pendientes
    ON pago_programado (estado, fecha_ejecucion);

CREATE UNIQUE INDEX ux_pago_programado_vigente
    ON pago_programado (tarjeta_id, fecha_ejecucion)
    WHERE estado IN ('PROGRAMADO','EJECUTANDO');
```

- `id` con una secuencia y formato `PGPROG-2026-%06d`.
- No guardar la cuenta completa: últimos 4 + hash, igual que `pago`.

## 4. API (extensión)

Todas las llamadas llevan `X-Cliente-Id`.

### Crear

```http
POST /v1/tarjetas/{tarjetaId}/pagos-programados
Idempotency-Key: <uuid opcional>
Content-Type: application/json

{
  "cuentaOrigen": "00451239908",
  "tipo": "MINIMO",
  "fechaEjecucion": "2026-12-15"
}
```

- `201` con el programado y el monto estimado del día (informativo).
- `400 DATOS_INVALIDOS`, `403 TARJETA_NO_AUTORIZADA` / `CUENTA_NO_AUTORIZADA`,
  `422 TARJETA_EN_COBRO_JURIDICO`, `422 FECHA_NO_PERMITIDA`,
  `409 PAGO_PROGRAMADO_DUPLICADO`.

### Consultar

```http
GET /v1/tarjetas/{tarjetaId}/pagos-programados
GET /v1/tarjetas/{tarjetaId}/pagos-programados/{id}
```

### Cancelar

```http
DELETE /v1/tarjetas/{tarjetaId}/pagos-programados/{id}
```

- `204` si estaba `PROGRAMADO`; `409` si ya se ejecutó o está en ejecución.

## 5. Clases y capas

### Dominio (`domain/model`)

- `PagoProgramado` (record/clase), `EstadoPagoProgramado`, `TipoPagoProgramado`.
- `PagoProgramadoRepository` (puerto):
  `guardar`, `buscarVigentePorTarjetaYFecha`, `listarPorTarjeta`,
  `tomarParaEjecutar(fecha, limite)`, `marcarEjecutado`, `marcarFallido`,
  `cancelar`.
- `ProgramarPagoPolicy`:
  - valida tarjeta/cuenta/fecha/estado;
  - decide el monto al ejecutar (`PoliticaDePago`).

### Casos de uso (`domain/usecase`)

- `ProgramarPagoUseCase`.
- `ConsultarPagosProgramadosUseCase`.
- `CancelarPagoProgramadoUseCase`.
- `EjecutarPagosProgramadosUseCase`:
  1. pide los programados de la fecha (Colombia) en estado `PROGRAMADO`;
  2. por cada uno, toma el registro con lock/lease y lo pasa a `EJECUTANDO`;
  3. calcula el monto del día;
  4. llama a `RegistrarPagoUseCase` con una clave
     `programado-{id}-{fecha}`;
  5. si el pago queda `APLICADO`, marca `EJECUTADO` y guarda `pagoId`;
  6. si falla por fondos, marca `FALLIDO` y notifica;
  7. si falla por timeout, deja `EJECUTANDO`/`INCIERTO` y reconcilia; no
     reintenta a ciegas.

### Infraestructura

- `PagoProgramadoR2dbcAdapter` con `DatabaseClient`.
- `EjecutorPagosProgramados` en `app-service`:
  - `Flux.interval(Duration.ofMinutes(5))` o `@Scheduled`;
  - ejecuta solo si la fecha/hora de Colombia corresponde a la ventana de
    ejecución (por ejemplo, 00:05–02:00 del día de la fecha límite);
  - usa `RelojPort` y `PoliticaDePago.ZONA_COLOMBIA`;
  - no bloquea el event loop.
- Endpoints en `reactive-web`: routers/handlers/DTOs, con el mismo
  `ApiExceptionHandler`.

## 6. Scheduler: diseño recomendado

- **Ventana:** ejecutar en la madrugada del día de la fecha límite en Colombia
  (por ejemplo, 00:05). No ejecutar a las 00:00 UTC: serían las 19:00 del día
  anterior en Colombia.
- **Selección:** `SELECT ... WHERE estado='PROGRAMADO' AND fecha_ejecucion =
  :hoyColombia FOR UPDATE SKIP LOCKED LIMIT :lote`. Así dos instancias no toman
  el mismo registro.
- **Idempotencia:** clave determinista `programado-{id}-{fecha}`; si el job
  corre dos veces, el pago no se duplica.
- **Monto:** recalcular el mínimo/total en el momento de ejecutar; el valor
  mostrado al programar es solo informativo.
- **Fondos insuficientes:** marcar `FALLIDO`, notificar; no reintentar en loop.
- **Timeout:** no asumir rechazo; consultar el core por la operación o dejar
  `INCIERTO` para reconciliación.
- **Cancelación:** si el usuario cancela antes de la ventana, el programado no
  se ejecuta; si el job ya lo tomó, responde 409.
- **Múltiples instancias:** el `SKIP LOCKED` + estado `EJECUTANDO` + lease
  resuelven la concurrencia; el índice único evita duplicados.

## 7. Pantalla

En la tarjeta seleccionada:

1. Botón **Programar pago**.
2. Modal/sección con:
   - tipo: mínimo o total (radio, `fieldset`/`legend`);
   - fecha de ejecución: por defecto la fecha límite, no editable o con mínimo
     hoy;
   - cuenta de origen enmascarada;
   - resumen del monto estimado;
   - botones Programar / Cancelar.
3. Lista de programados con estado y acción Cancelar.
4. Mensajes:
   - éxito con `aria-live="polite"`;
   - error junto al campo o general con `role="alert"` y foco;
   - estados `PROGRAMADO`, `EJECUTADO`, `FALLIDO`, `CANCELADO` con texto, no solo
     color.
5. WCAG: labels, foco visible, targets de 44 px, contraste, teclado, sin
   almacenamiento de datos de tarjeta/cuenta.

## 8. Pruebas mínimas

- Unitarias:
  - política de programación (fecha, tipo, estado, monto);
  - cálculo del monto al ejecutar con el reloj fijo;
  - cancelación.
- Integración:
  - crear, listar y cancelar;
  - crear duplicado → 409;
  - tarjeta ajena → 403;
  - COBRO_JURIDICO → 422;
  - ejecución con fondos → APLICADO y `EJECUTADO`;
  - ejecución sin fondos → FALLIDO;
  - dos instancias del job no ejecutan dos veces (concurrencia);
  - reintento del job con la misma clave no duplica;
  - fecha límite en Colombia (borde 04:59:59Z / 05:00:00Z).
- Frontend:
  - programar mínimo/total, validaciones, lista, cancelar;
  - axe sin violaciones.
- Rendimiento: el job no debe bloquear el `GET`; medir con k6 el flujo normal
  mientras el job corre.

## 9. Observabilidad

- Métricas: programados creados, ejecutados, fallidos, cancelados, duración del
  job, cola de ejecución.
- Logs sin PAN/cuenta completa; incluir `pagoProgramadoId` y `pagoId`.
- Alerta si un programado sigue `EJECUTANDO` más de X minutos.
- Trazabilidad: `pagoProgramadoId` → `pagoId` → idempotency key.

## 10. Checklist de implementación

- [ ] Migración `pago_programado` + índices.
- [ ] Modelo, estados y puerto.
- [ ] Casos de uso de programar/consultar/cancelar/ejecutar.
- [ ] Adaptador R2DBC y pruebas.
- [ ] Routers/handlers/DTOs y errores.
- [ ] Job con `Flux.interval` y `SKIP LOCKED`.
- [ ] Reutilizar `RegistrarPagoUseCase` con clave determinista.
- [ ] Pantalla y accesibilidad.
- [ ] Pruebas de concurrencia, fecha Colombia y fondos.
- [ ] Documentar en `DECISIONES.md` y `RIESGOS.md`.

## 11. Errores comunes que debes evitar

- Ejecutar a las 00:00 UTC (19:00 del día anterior en Colombia).
- Calcular el monto al programar y no al ejecutar: el mínimo cambia con los
  pagos y con el corte.
- Reintentar el job sin clave idempotente: duplica el pago.
- Cancelar un programado ya tomado por el job sin coordinación.
- Ignorar COBRO_JURIDICO o una tarjeta cancelada.
- No distinguir timeout de rechazo: un timeout es “no sé”, no “falló”.
- Agregar la entidad sin actualizar `DECISIONES.md` y `RIESGOS.md`.

## 12. Comandos

```bash
make test-back          # unitarias + integración
make test-front         # pantalla y axe
make test-a11y
make up                 # API + pantalla
```

Con esto un junior puede agregar el pago programado sin tocar el flujo normal de
pago ni romper la concurrencia, la idempotencia o la zona horaria.
