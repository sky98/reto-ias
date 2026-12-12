# Prueba técnica — Desarrollador de Software (Full-Stack) — DS-FS-20261210-kevw

## 1. Antes de empezar

- Tienes 120 minutos desde que abres este documento. Registra en DECISIONES.md la hora de inicio, la hora en que terminaste la Parte 1 y la hora de fin.
- Lee todo el enunciado antes de empezar. Las tres partes son obligatorias.
- Tiempo sugerido: Parte 1 30 min · Parte 2 25 min · Parte 3 20 min · DECISIONES.md 12 min.
- Si el tiempo no alcanza, trabaja en este orden: Parte 1, Parte 2, Parte 3. Entrega lo que tengas y explica en DECISIONES.md qué faltó y cómo lo resolverías.
- No se espera: más de un corte vertical; diseño visual propio de alta fidelidad; despliegue en la nube; integración con proveedores reales de autenticación; más endpoints, pantallas o entidades de los indicados.
- Si algo es ambiguo, no preguntes: decide, documenta el supuesto en DECISIONES.md y sigue.
- Se valora la solución más adecuada para el contexto descrito: rendimiento, seguridad, mantenibilidad y buenas prácticas. Que funcione no basta.

## 2. Contexto de negocio

Banco Guayacán (entidad ficticia) tiene 1,1 millones de tarjetas de crédito. Se pagan desde el portal web con débito a cuentas de ahorros. En el último semestre se recibieron 74 reclamos por pagos de tarjeta: 29 de clientes que escribieron el valor como se escribe en Colombia (1.250.000) y se pagó otro valor, 26 de clientes reportados en mora aunque pagaron el mínimo que el portal les mostraba y 19 a quienes no se les recibió el pago porque su tarjeta estaba bloqueada por pérdida o cancelada. El martes 15 de diciembre, fecha límite de pago del ciclo 30 y día de pago de quincena, el portal dejó de mostrar las tarjetas entre las 7 y las 9 de la noche y 1.611 pagos se debitaron dos veces.

## 3. Objetivo

Construir un corte vertical funcional del flujo «Pagar tarjeta de crédito» (API con persistencia y la pantalla que la consume), analizar el incidente del 15 de diciembre y dejar el corte listo para que otro desarrollador lo extienda.

## 4. Datos iniciales y glosario

Estos son los únicos insumos de la prueba. No necesitas buscar información externa.

### 4.1 Datos de ejemplo

Los datos reflejan el estado del miércoles 16 de diciembre de 2026 a las 15:00:00 UTC (10:00 en Colombia). Todas las tarjetas son del ciclo 30: corte el 30 de noviembre de 2026 y fecha límite de pago el 15 de diciembre de 2026.

#### Tarjetas (valores al corte, en COP)

| id | cliente_id | numero | franquicia | estado | cupo_total | interes_mora | cuota_manejo | interes_corriente | capital_facturado | capital_no_facturado |
|---|---|---|---|---|---|---|---|---|---|---|
| TC-118204 | P-3017 | 4111220003188821 | VISA | ACTIVA | 8.000.000 | 12.480 | 54.900 | 182.340 | 610.000 | 3.420.000 |
| TC-118377 | P-3017 | 5300710022413391 | MASTERCARD | BLOQUEADA | 3.000.000 | 0 | 32.500 | 41.870 | 205.000 | 640.000 |
| TC-118590 | P-3017 | 4111220005970640 | VISA | CANCELADA | 1.500.000 | 0 | 0 | 6.300 | 0 | 0 |
| TC-220871 | P-4450 | 4111220077451203 | VISA | ACTIVA | 5.000.000 | 0 | 29.900 | 88.000 | 300.000 | 1.200.000 |
| TC-301557 | P-5562 | 5300710099165577 | MASTERCARD | COBRO_JURIDICO | 2.000.000 | 145.600 | 0 | 0 | 0 | 1.870.000 |

#### Pagos registrados desde el corte

La columna estado la escribe el core de depósitos: APLICADO cuando el débito quedó en firme y REVERSADO cuando devolvió el débito después de aplicarlo.

| id | tarjeta | cuenta_origen | monto (COP) | estado | canal | recibido_en (UTC) |
|---|---|---|---|---|---|---|
| PG-2026-0081150 | TC-118204 | 00451239908 | 300.000 | APLICADO | WEB | 2026-12-01T03:20:00Z |
| PG-2026-0081377 | TC-118204 | 00451239917 | 400.000 | REVERSADO | WEB | 2026-12-05T14:05:00Z |
| PG-2026-0081902 | TC-118204 | 00451239908 | 250.000 | APLICADO | OFICINA | 2026-12-10T16:30:00Z |
| PG-2026-0082010 | TC-118377 | 00451239908 | 279.370 | APLICADO | WEB | 2026-12-11T13:15:00Z |
| PG-2026-0082655 | TC-118204 | 00451239908 | 120.000 | APLICADO | WEB | 2026-12-16T02:40:00Z |

#### Sesión simulada

La pantalla trabaja con el cliente P-3017. Su sesión simulada entrega `clienteId = P-3017`, sus tarjetas (TC-118204, TC-118377 y TC-118590) y sus cuentas de ahorros (00451239908 y 00451239917). Cuentas de los otros clientes: P-4450, 00460077120; P-5562, 00470031288.

#### Volumen de pagos de tarjeta en el portal web

| franja | pagos por minuto |
|---|---|
| día normal, hora de más pagos | 180 |
| fecha límite de un ciclo, 19:00 a 21:00 (hora de Colombia) | 900 |
| 15 de diciembre de 2026, 19:00 a 21:00: fecha límite del ciclo 30 (412.000 tarjetas) y pago de quincena | 1.400 |

#### Extracto de registros del incidente del 15 de diciembre (horas en UTC)

```text
01 2026-12-15T23:40:12.000Z INFO  ops     despliegue del frontal web 3.1.4 (estilos del menú) completado
02 2026-12-15T23:55:00.000Z INFO  api     pagos_min=410 p95=420ms pool=6/30 pendientes=0
03 2026-12-16T00:00:00.000Z INFO  core    nómina de quincena: inicio, 1.180 lotes
04 2026-12-16T00:05:00.000Z INFO  api     pagos_min=1.120 p95=2.050ms pool=30/30 pendientes=9
05 2026-12-16T00:05:30.000Z INFO  core    debito p95: web=2.700ms oficinas=2.750ms
06 2026-12-16T00:09:41.220Z WARN  r2dbc   pool=30/30 pendientes=58
07 2026-12-16T00:09:49.880Z ERROR gw      POST /v3/pagos tarjeta=TC-7781204 504 dur=8000ms
08 2026-12-16T00:09:49.990Z INFO  web     reintento automático POST /v3/pagos tarjeta=TC-7781204 intento=2/3
09 2026-12-16T00:09:52.300Z INFO  api     POST /v3/pagos tarjeta=TC-7781204 pago=PG-2026-7930112 201 dur=10.410ms debito=APROBADO
10 2026-12-16T00:10:03.004Z ERROR gw      GET /v3/tarjetas/TC-6620871/estado 504 dur=8000ms
11 2026-12-16T00:12:00.000Z INFO  db      cpu=28% espera_bloqueos_p95=35ms conexiones_activas=30
12 2026-12-16T00:14:10.552Z INFO  api     POST /v3/pagos tarjeta=TC-7781204 pago=PG-2026-7930547 201 dur=20.560ms debito=APROBADO
13 2026-12-16T00:15:00.000Z WARN  soporte 140 llamadas: «no carga mi tarjeta» y «me cobraron dos veces»
14 2026-12-16T00:20:00.000Z INFO  ops     cambio de emergencia: frontal revertido a 3.1.3
15 2026-12-16T00:24:18.000Z WARN  r2dbc   pool=30/30 pendientes=171
16 2026-12-16T00:25:00.000Z INFO  core    oficinas: pagos_tarjeta=1.020 debito_p95=2.800ms errores=0
17 2026-12-16T00:30:00.000Z INFO  ops     cambio de emergencia: pool r2dbc 30→60 y timeout de la pasarela 8s→15s
18 2026-12-16T00:36:40.000Z WARN  r2dbc   pool=60/60 pendientes=236
19 2026-12-16T00:37:12.441Z ERROR gw      POST /v3/pagos tarjeta=TC-6301557 504 dur=15000ms
20 2026-12-16T00:40:00.000Z INFO  api     pagos_min=3.410 reintentos_web=61% p95=14.200ms
21 2026-12-16T00:45:00.000Z WARN  core    debitos_duplicados web=1.204 oficinas=0
22 2026-12-16T00:50:00.000Z INFO  ops     cambio de emergencia: reintento automático del frontal desactivado (web.pagos.reintentos=0)
23 2026-12-16T00:58:00.000Z INFO  api     pagos_min=1.390 reintentos_web=0% p95=3.150ms pool=60/60 pendientes=14
24 2026-12-16T01:05:00.000Z INFO  ops     hotfix 3.1.5: débito al core fuera de la transacción; la fila de la tarjeta se bloquea solo para registrar el pago
25 2026-12-16T01:10:00.000Z INFO  api     pagos_min=1.410 p95=2.980ms pool=5/60 pendientes=0
26 2026-12-16T01:12:00.000Z INFO  core    debito p95: web=2.650ms oficinas=2.700ms; nómina avance=58%
27 2026-12-16T01:30:00.000Z WARN  soporte 2.380 llamadas desde las 19:00; 1.611 débitos duplicados por reversar; 940 tarjetas con saldo a favor
28 2026-12-16T02:35:00.000Z INFO  core    nómina de quincena: fin; debito p95 web=310ms
29 2026-12-16T02:40:00.512Z INFO  api     POST /v3/pagos tarjeta=4111220003188821 cuenta=00451239908 monto=120000 pago=PG-2026-0082655 201 dur=380ms
30 2026-12-16T02:45:00.000Z INFO  ops     servicio estable; pool r2dbc 60→30 sin novedad
```

### 4.2 Contrato de API o sistema bajo prueba

#### API del nuevo flujo (la construyes tú)

En todas las llamadas, el encabezado `X-Cliente-Id` identifica al cliente autenticado (la sesión se simula). Los ejemplos corresponden al instante de los datos de 4.1.

`GET /v1/tarjetas/{tarjetaId}/estado`

- 200: `{"tarjeta":{"id":"TC-118204","numero":"XXXXXXXXXXXX8821","franquicia":"VISA","estado":"ACTIVA"},"fechaCorte":"2026-11-30","fechaLimitePago":"2026-12-15","situacion":"EN_MORA","pendiente":{"interesMora":0,"cuotaManejo":0,"interesCorriente":0,"capitalFacturado":489720,"capitalNoFacturado":3420000},"pagoMinimoPendiente":489720,"pagoTotalPendiente":3909720,"cupoDisponible":0}`
- 403 `TARJETA_NO_AUTORIZADA`: la tarjeta no es del cliente o no existe (la misma respuesta en los dos casos).

`POST /v1/tarjetas/{tarjetaId}/pagos`

- Cuerpo: `{"cuentaOrigen":"00451239908","monto":500000}`. `monto`: entero en pesos.
- 201: `{"id":"PG-2026-0083001","estado":"APLICADO","monto":500000,"cuentaOrigen":"XXXXXXX9908","recibidoEn":"2026-12-16T15:00:00Z","imputacion":{"interesMora":0,"cuotaManejo":0,"interesCorriente":0,"capitalFacturado":489720,"capitalNoFacturado":10280},"pagoMinimoPendiente":0,"pagoTotalPendiente":3409720,"situacion":"AL_DIA","cupoDisponible":4590280}`
- 400 `DATOS_INVALIDOS`, con la lista de campos y mensajes.
- 403 `TARJETA_NO_AUTORIZADA`.
- 403 `CUENTA_NO_AUTORIZADA`: la cuenta de origen no es del cliente.
- 422 `TARJETA_EN_COBRO_JURIDICO`.
- 422 `MONTO_NO_PERMITIDO`: el monto no cumple el mínimo de 4.3.
- 422 `PAGO_EXCEDE_DEUDA`: `detalle` trae el `pagoTotalPendiente` vigente.
- 422 `FONDOS_INSUFICIENTES`: el core de depósitos rechazó el débito.

Formato de error: `{"codigo":"...","mensaje":"...","campos":[{"campo":"monto","mensaje":"..."}],"detalle":{}}`

#### Core de depósitos (lo simulas tú)

El core debita la cuenta de origen y responde `APROBADO` o `FONDOS_INSUFICIENTES`. En tu corte, simúlalo dentro del servidor con una demora configurable (300 ms por defecto): la cuenta 00451239917 responde `FONDOS_INSUFICIENTES` y las demás, `APROBADO`. Un pago solo queda APLICADO si el débito se aprueba.

#### Versión 3.1 en producción (solo para el incidente)

`POST /v3/pagos` abre una transacción, bloquea la fila de la tarjeta, llama al core de depósitos para debitar la cuenta (espera hasta 10 segundos), registra el pago y confirma; la conexión a la base de datos queda tomada durante todo ese tiempo. No valida si el pago supera la deuda. `GET /v3/tarjetas/{id}/estado` usa el mismo pool R2DBC de 30 conexiones. La pasarela corta a los 8 segundos con 504, aunque el servidor siga procesando. El frontal 3.1 reintenta automáticamente, hasta 2 veces, un pago que recibe 504 o error de red. El core debita en 300 ms (p95); los días de quincena, de 19:00 a 21:30 (hora de Colombia), corre la nómina y el débito sube hasta 3 segundos en todos los canales. La central de autorizaciones, que aprueba las compras con tarjeta, recibe los cupos actualizados en un archivo nocturno a las 2:00.

### 4.3 Glosario del dominio

- Cliente autenticado: persona (prefijo P-), identificada por `X-Cliente-Id`.
- Número de la tarjeta: 16 dígitos. Es un dato sensible: fuera del servidor solo se muestran los últimos 4.
- Estados de la tarjeta: ACTIVA; BLOQUEADA (por pérdida, robo o sospecha de fraude: no admite compras); CANCELADA (el cliente la canceló y conserva la deuda); COBRO_JURIDICO (la deuda pasó a cobro externo y solo se paga en oficina). Las tarjetas ACTIVA, BLOQUEADA y CANCELADA reciben pagos.
- Corte: el día de corte el banco factura. Los valores al corte de la tabla de tarjetas ya incluyen todos los pagos aplicados hasta el final del día de corte.
- Conceptos de la deuda, en orden de imputación: 1) intereses de mora, 2) cuota de manejo y seguros, 3) intereses corrientes, 4) capital facturado (cuotas del mes) y 5) capital no facturado (cuotas de los meses siguientes).
- Imputación: un pago cubre por completo un concepto antes de pasar al siguiente. Los pagos se imputan en el orden en que se recibieron.
- Pendiente de un concepto: su valor al corte menos lo que le imputan los pagos APLICADO recibidos después del día de corte. Un pago REVERSADO no se imputa.
- Pago mínimo pendiente: suma de lo pendiente en los conceptos 1 a 4. Pago total pendiente: suma de lo pendiente en los cinco conceptos.
- Situación: EN_MORA si ya terminó el día de la fecha límite y el pago mínimo pendiente es mayor que cero; si no, AL_DIA. La tarjeta sale de mora en el instante en que su pago mínimo pendiente llega a cero. Los intereses de mora posteriores al corte se liquidan en el corte siguiente: este flujo no los calcula.
- Cupo disponible: cupo total menos el capital pendiente (facturado y no facturado). Es 0 si la tarjeta está EN_MORA o si no está ACTIVA.
- Monto de un pago: pesos enteros, desde 10.000. Si el pago total pendiente es menor que 10.000, el monto debe ser exactamente ese valor. Nunca supera el pago total pendiente: el banco no deja saldos a favor.
- Montos en pantalla: en Colombia se escriben con punto como separador de miles y sin decimales (1.250.000).
- Día: calendario en hora de Colombia (UTC−5, sin horario de verano).


## 5. Lo que debes resolver

### 5.1 Parte 1: Corte vertical: API y persistencia (30 min)

Construir desde cero los 2 endpoints y las 2 entidades descritos, con sus reglas de negocio y pruebas.

Implementa los endpoints de 4.2 con las entidades Tarjeta y Pago, los datos de 4.1 cargados al iniciar y 300 pagos históricos APLICADO de la tarjeta TC-118204, recibidos entre 2018 y el 29 de noviembre de 2026, generados por script. Aplica las reglas de 4.3 y simula el core de depósitos como lo describe 4.2.

Entregables de esta parte: código del servidor, pruebas del servidor, README.md.

### 5.2 Parte 2: Corte vertical: interfaz (25 min)

Construir la pantalla y el formulario que consumen tu API, con validación coherente en cliente y servidor, accesibilidad WCAG 2.2 AA y protección de los datos sensibles en ambas capas.

Construye en Angular una sola pantalla «Pagar tarjeta de crédito»: arriba, la tarjeta elegida de la sesión simulada, con su situación, fecha límite, pago mínimo y pago total pendientes; abajo, el formulario de pago con la cuenta de origen y el valor (pago mínimo, pago total u otro valor). Al pagar, muestra la imputación y el estado actualizado. Los errores de 4.2 van junto a su campo o como mensaje general.

Entregables de esta parte: código del cliente, pruebas del cliente.

### 5.3 Parte 3: Incidente, riesgos y extensión (20 min)

Analizar el incidente descrito, que cruza cliente y servidor, registrar los riesgos técnicos y dejar una guía para que un desarrollador junior extienda el corte.

Con los registros de 4.1, explica en INCIDENTE.md qué pasó el 15 de diciembre: cronología, hipótesis descartadas con la línea que lo demuestra, causa raíz y capa, corrección inmediata y permanente, y cómo tu corte evita que se repita. En RIESGOS.md, los riesgos técnicos de tu corte con probabilidad, impacto y mitigación. En GUIA-EXTENSION.md, una guía para que un desarrollador junior agregue el pago programado: el cliente deja programado el pago mínimo o el total para su fecha límite y el banco lo ejecuta ese día, en la API y en la pantalla.

Entregables de esta parte: INCIDENTE.md, RIESGOS.md, GUIA-EXTENSION.md.


## 6. Requisitos no funcionales y restricciones

- Stack obligatorio, sin sustituciones: servidor en Java 17 o superior con Spring Boot 3 y Spring WebFlux (modelo reactivo de punta a punta, no Spring MVC); cliente en Angular 17 o superior con TypeScript y RxJS. Base de datos a tu elección, coherente con el modelo reactivo, que se levanta con un solo comando.
- Rendimiento: `GET /v1/tarjetas/TC-118204/estado` con p95 de hasta 150 ms y 50 solicitudes concurrentes, con el core simulado a 3 segundos y 50 pagos en curso.
- Concurrencia: una tarjeta puede recibir varios pagos a la vez; nunca queda saldo a favor.
- Red: la pasarela corta a los 8 segundos con 504 aunque el servidor siga procesando.
- Fechas en UTC en servidores y base de datos; instantes en ISO-8601 UTC. Dinero en pesos enteros.
- Datos sensibles: el número de la tarjeta y la cuenta solo salen del servidor con sus últimos 4 dígitos y no quedan completos en registros; ningún dato de tarjetas ni pagos va al almacenamiento del navegador.
- Autenticación simulada con `X-Cliente-Id`; la autorización es obligatoria.
- Interfaz: WCAG 2.2 AA; Chrome, Edge y Firefox.

## 7. Verificación y calidad

Tu entrega debe incluir pruebas automatizadas que se ejecuten con un solo comando documentado en el README, y al menos una verificación no funcional: una medición de rendimiento del endpoint más exigido y una revisión automática de accesibilidad de la pantalla. Indica en DECISIONES.md qué probaste, qué no y por qué.

## 8. Registro de decisiones

DECISIONES.md es obligatorio y se evalúa tanto como la solución. Registra cada decisión que tomes, no solo las grandes: tecnología, arquitectura, patrones, diseño, datos, seguridad, rendimiento, pruebas y lo que decidiste no hacer. Para cada una explica qué alternativas consideraste y por qué elegiste la tuya en este contexto. En la sustentación tendrás que defender cada decisión registrada.

```markdown
# Registro de decisiones — DS-FS-20261210-kevw
Inicio: <hora> · Fin de la Parte 1: <hora> · Fin: <hora>

## Supuestos
| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|

## Decisiones
### D-01 <Título corto>
- **Tema:** stack | arquitectura | patrón | diseño | datos | seguridad | rendimiento | pruebas | operación | proceso | otro
- **Contexto:** qué problema o restricción obliga a decidir.
- **Alternativas consideradas:** al menos dos, con pros y contras en este contexto.
- **Decisión:** qué elegí.
- **Por qué:** la razón determinante, con datos del enunciado si aplica.
- **Consecuencias y trade-offs:** qué gano, qué sacrifico, qué deuda acepto.
- **Dónde se ve:** archivo, componente, commit o artefacto.

(Una entrada por cada decisión: no solo las grandes. Incluye lo que decidiste no hacer.)

## Lo que dejé fuera y por qué

## Si tuviera más tiempo
```

## 9. Uso de IA

Puedes usar asistentes de IA durante la prueba. No necesitas entregar tus conversaciones con la IA.
Ten presente que la evaluación no termina con la entrega. En una sustentación de 30 minutos, sin asistencia de IA, tendrás que:
- explicar tu solución de memoria y recorrerla sin ayuda;
- defender cada decisión de DECISIONES.md y las alternativas que descartaste;
- adaptar tu solución en vivo a un cambio que se te planteará;
- responder por cualquier parte de lo que entregaste.

Lo que no puedas explicar o defender en la sustentación no cuenta como evidencia, aunque esté en la entrega. Usa la IA como apoyo, pero toma tú cada decisión y asegúrate de entender todo lo que entregas.

## 10. Criterio de completitud

Tu prueba está completa cuando se cumple todo lo siguiente:
- Parte 1: Los endpoints responden según las reglas de negocio y sus pruebas pasan con un solo comando.
- Parte 2: La pantalla y el formulario funcionan contra tu API, la validación es coherente en ambas capas y las pruebas pasan.
- Parte 3: INCIDENTE.md ubica la causa raíz en la capa correcta con evidencia y GUIA-EXTENSION.md permite extender el corte sin ayuda.
- DECISIONES.md registra cada decisión con sus alternativas y las tres horas.

Una parte incompleta se evalúa por lo que muestra; lo que no alcanzaste a hacer se explorará en la sustentación.

## 11. Entrega

Entrega un repositorio Git con commits pequeños y descriptivos (la historia de commits se revisa) y un README con los comandos para instalar, ejecutar y probar.

Archivos obligatorios:
- `README.md`
- `DECISIONES.md`
- `INCIDENTE.md`
- `RIESGOS.md`
- `GUIA-EXTENSION.md`
