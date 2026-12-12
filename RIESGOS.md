# Riesgos técnicos del corte

Probabilidad e impacto: **A** alta, **M** media, **B** baja. Cada riesgo incluye
la mitigación implementada o la deuda explícita.

| # | Riesgo | Prob. | Impacto | Mitigación / estado |
|---|---|---|---|---|
| R-01 | Reserva huérfana si el proceso cae entre TX1 y TX2 | M | A | `expira_en` (60 s) + validación que ignora vencidas + job cada 30 s. Probado el camino feliz; la caída del proceso queda como deuda operativa |
| R-02 | Timeout del core: ¿debitó o no? | M | A | En la simulación, cancelar `Mono.delay` garantiza que no hubo débito y se marca `RECHAZADO`. En producción se requiere estado `INCIERTO` + reconciliación; documentado en DECISIONES D-09 |
| R-03 | Core más lento que el timeout interno | M | M | Timeout 6 s < pasarela 8 s; respuesta 503 `CORE_NO_DISPONIBLE`; el front no reintenta solo. El core del reto está configurado a 300 ms y 3 s en perfiles |
| R-04 | Agotamiento del pool por transacciones largas | B | A | El core se llama fuera de la transacción; TX1/TX2 duran milisegundos; pool 20; prueba k6 con 50 pagos en curso |
| R-05 | Dos pagos simultáneos dejan saldo a favor | B | A | Lock de la tarjeta + reserva `PENDIENTE` + validación de capacidad; prueba `dosPagosGrandesSimultaneosNoDejanSaldoAFavor` |
| R-06 | Clave de idempotencia regenerada o no enviada | M | M | El front la crea por intención y la conserva hasta éxito o edición; índice único + hash; prueba de reintento tras 504; si no se envía, el contrato sigue funcionando pero no hay protección |
| R-07 | Reintento manual de un pago que el servidor ya aplicó | M | A | La misma clave devuelve el mismo pago (201) sin segundo débito; si está `PENDIENTE`, 409 `PAGO_EN_PROCESO`; si la clave llega con otros datos, 409 |
| R-08 | UI desactualizada durante los 3 s de una reserva | M | B | El GET solo muestra `APLICADO`; la validación cuenta `PENDIENTE`; el usuario puede recibir 422 por una reserva y refrescar. Se documenta |
| R-09 | Error de zona horaria en el corte o en la mora | B | A | `finDiaColombia` y `America/Bogota`; pruebas del borde 04:59:59Z / 05:00:00Z; reloj fijo al snapshot |
| R-10 | Pago del día de corte imputado dos veces | B | A | Filtro `recibidoEn >= fin del día de corte`; prueba con el pago de las 03:20Z; el ejemplo del GET coincide (489.720) |
| R-11 | Datos sensibles en logs o en la base | B | A | Últimos 4 + hash; no se loguea cuerpo ni PAN/cuenta; el front no usa `localStorage`/`sessionStorage`; revisar logs antes de entregar |
| R-12 | `X-Cliente-Id` falsificable (autenticación simulada) | A | M | Fuera de alcance por el enunciado; se documenta como limitación y se recomienda mTLS/API Gateway en producción |
| R-13 | Sin rate limiting ni protección de abuso | M | M | Fuera del alcance; se recomienda en el API Gateway; el corte no expone endpoints extra |
| R-14 | Job de limpieza duplicado en varias instancias | B | M | La sentencia es idempotente (`UPDATE ... WHERE estado='PENDIENTE' AND expira_en <= now()`); no requiere lock |
| R-15 | Seed duplicado o prueba no reproducible | B | M | `ON CONFLICT DO NOTHING`, secuencia reiniciable en pruebas, 300 históricos deterministas; `make reset` |
| R-16 | Pruebas de integración comparten la BD de desarrollo | M | B | `@BeforeEach` borra solo los pagos nuevos y reinicia la secuencia; mejora futura: base `pagos_test` separada |
| R-17 | Testcontainers no funciona con Docker 29 local | A | B | Se usa el PostgreSQL de Compose; documentado en README/DECISIONES; se puede reactivar con Docker API ≥ 1.40 |
| R-18 | Accesibilidad automatizada incompleta | A | M | axe-core cubre labels/roles/estructura; `color-contrast` desactivado en jsdom; checklist manual de foco, teclado, contraste, zoom 200 % y lectores |
| R-19 | Medición de rendimiento no representativa | M | M | k6 con 50 VUs, 50 pagos de 10.000, core 3 s, calentamiento, p95 y máquina documentada; no se usa el promedio |
| R-20 | Consulta del GET costosa al crecer el histórico | B | B | Índice `(tarjeta_id, estado, recibido_en)` y filtro por fecha; proyección `tarjeta_saldo` como mejora |
| R-21 | Extensión de pago programado rompe el límite de 2 entidades | B | B | Es una extensión explícita: agrega `PagoProgramado`; la guía lo advierte y no se implementa en el corte |
| R-22 | Reloj fijo oculta problemas de tiempo real | M | B | `RELOJ_MODO=sistema` para operación; el fijo es solo para reproducir el contrato |
| R-23 | Código de error nuevo sin mapeo HTTP | B | M | `switch` exhaustivo sobre `CodigoError`; el compilador obliga a mapear |
| R-24 | Detalle de `PAGO_EXCEDE_DEUDA` no refleja una reserva en curso | B | B | Se devuelve el total visible; mejora: añadir `detalle.montoMaximo` (APLICADO + PENDIENTE) |
| R-25 | Reversión de los 1.611 duplicados y 940 saldos a favor | A | A | Fuera del flujo nuevo; requiere conciliación de datos y comunicación. Se documenta en INCIDENTE |
| R-26 | Dependencia de Docker para pruebas y ejecución | A | M | Es el mecanismo del reto (“un solo comando”); se documentan requisitos y comandos |
| R-27 | `recibidoEn` definido en la confirmación | B | B | Supuesto S-04; el lock serializa y mantiene el orden; si se exige el instante de la solicitud, recalcular imputaciones |
| R-28 | Frontend Angular 22 muy nuevo | M | B | Versión fijada en `package.json`; Node 26 soportado por los `engines`; build y tests verificados |

## Riesgos residuales que quedan como deuda

- Reconciliación real con el core y estado `INCIERTO`.
- Rate limiting, autenticación real y autorización por roles.
- Pruebas E2E en navegador real (Chromium/Firefox) y contraste automático.
- Proyección de saldo para volúmenes mayores.
- Base de datos de pruebas aislada.
- Job de reversión/conciliación de los duplicados históricos.
