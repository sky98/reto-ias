package co.com.guayacan.pagos.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.core.delay-ms=10"})
class PagoApiIntegrationTest {

    /**
     * Las pruebas usan el PostgreSQL de docker-compose. Testcontainers 1.21.x
     * negocia con API Docker 1.32 y el Docker 29 local exige 1.40; por eso no
     * se usa aquí. El Makefile levanta la base antes de ejecutar las pruebas.
     */
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.r2dbc.url", () -> System.getenv().getOrDefault(
                "TEST_R2DBC_URL", "r2dbc:postgresql://localhost:5432/pagos"));
        registry.add("spring.r2dbc.username", () -> System.getenv().getOrDefault(
                "TEST_R2DBC_USERNAME", "pagos"));
        registry.add("spring.r2dbc.password", () -> System.getenv().getOrDefault(
                "TEST_R2DBC_PASSWORD", "pagos"));
    }

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private DatabaseClient databaseClient;

    @BeforeEach
    void limpiarPagosNuevos() {
        databaseClient.sql("DELETE FROM pago WHERE id LIKE 'PG-2026-0083%'")
                .fetch().rowsUpdated()
                .then(databaseClient.sql("ALTER SEQUENCE pago_id_seq RESTART WITH 83001")
                        .fetch().rowsUpdated())
                .block();
    }

    private WebTestClient.ResponseSpec getEstado(String tarjeta, String cliente) {
        return webTestClient.get()
                .uri("/v1/tarjetas/{tarjetaId}/estado", tarjeta)
                .header("X-Cliente-Id", cliente)
                .exchange();
    }

    private WebTestClient.ResponseSpec post(
            String tarjeta, String cliente, long monto, String cuenta, String idempotencyKey) {
        WebTestClient.RequestBodySpec request = webTestClient.post()
                .uri("/v1/tarjetas/{tarjetaId}/pagos", tarjeta)
                .header("X-Cliente-Id", cliente)
                .contentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return request.bodyValue(Map.of("cuentaOrigen", cuenta, "monto", monto)).exchange();
    }

    @Test
    void getEstadoDevuelveElEjemploDelEnunciado() {
        getEstado("TC-118204", "P-3017")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tarjeta.id").isEqualTo("TC-118204")
                .jsonPath("$.tarjeta.numero").isEqualTo("XXXXXXXXXXXX8821")
                .jsonPath("$.tarjeta.estado").isEqualTo("ACTIVA")
                .jsonPath("$.fechaCorte").isEqualTo("2026-11-30")
                .jsonPath("$.fechaLimitePago").isEqualTo("2026-12-15")
                .jsonPath("$.situacion").isEqualTo("EN_MORA")
                .jsonPath("$.pendiente.interesMora").isEqualTo(0)
                .jsonPath("$.pendiente.cuotaManejo").isEqualTo(0)
                .jsonPath("$.pendiente.interesCorriente").isEqualTo(0)
                .jsonPath("$.pendiente.capitalFacturado").isEqualTo(489720)
                .jsonPath("$.pendiente.capitalNoFacturado").isEqualTo(3420000)
                .jsonPath("$.pagoMinimoPendiente").isEqualTo(489720)
                .jsonPath("$.pagoTotalPendiente").isEqualTo(3909720)
                .jsonPath("$.cupoDisponible").isEqualTo(0);
    }

    @Test
    void tarjetaAjenaEInexistenteRespondenElMismo403() {
        getEstado("TC-118204", "P-4450")
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.codigo").isEqualTo("TARJETA_NO_AUTORIZADA");

        getEstado("TC-999999", "P-3017")
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.codigo").isEqualTo("TARJETA_NO_AUTORIZADA");
    }

    @Test
    void bloqueadaYCanceladaSePuedenConsultar() {
        getEstado("TC-118377", "P-3017")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tarjeta.estado").isEqualTo("BLOQUEADA")
                .jsonPath("$.situacion").isEqualTo("AL_DIA")
                .jsonPath("$.pagoMinimoPendiente").isEqualTo(0)
                .jsonPath("$.pagoTotalPendiente").isEqualTo(640000)
                .jsonPath("$.cupoDisponible").isEqualTo(0);

        getEstado("TC-118590", "P-3017")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tarjeta.estado").isEqualTo("CANCELADA")
                .jsonPath("$.situacion").isEqualTo("EN_MORA")
                .jsonPath("$.pagoMinimoPendiente").isEqualTo(6300)
                .jsonPath("$.pagoTotalPendiente").isEqualTo(6300)
                .jsonPath("$.cupoDisponible").isEqualTo(0);
    }

    @Test
    void postAplicaElPagoYDevuelveLaImputacion() {
        post("TC-118204", "P-3017", 500_000, "00451239908", null)
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.id").isEqualTo("PG-2026-0083001")
                .jsonPath("$.estado").isEqualTo("APLICADO")
                .jsonPath("$.monto").isEqualTo(500000)
                .jsonPath("$.cuentaOrigen").isEqualTo("XXXXXXX9908")
                .jsonPath("$.recibidoEn").isEqualTo("2026-12-16T15:00:00Z")
                .jsonPath("$.imputacion.interesMora").isEqualTo(0)
                .jsonPath("$.imputacion.cuotaManejo").isEqualTo(0)
                .jsonPath("$.imputacion.interesCorriente").isEqualTo(0)
                .jsonPath("$.imputacion.capitalFacturado").isEqualTo(489720)
                .jsonPath("$.imputacion.capitalNoFacturado").isEqualTo(10280)
                .jsonPath("$.pagoMinimoPendiente").isEqualTo(0)
                .jsonPath("$.pagoTotalPendiente").isEqualTo(3409720)
                .jsonPath("$.situacion").isEqualTo("AL_DIA")
                .jsonPath("$.cupoDisponible").isEqualTo(4590280);

        getEstado("TC-118204", "P-3017")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.situacion").isEqualTo("AL_DIA")
                .jsonPath("$.pagoTotalPendiente").isEqualTo(3409720)
                .jsonPath("$.cupoDisponible").isEqualTo(4590280);
    }

    @Test
    void postConFondosInsuficientesNoCambiaLaDeuda() {
        post("TC-118204", "P-3017", 10_000, "00451239917", null)
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.codigo").isEqualTo("FONDOS_INSUFICIENTES");

        getEstado("TC-118204", "P-3017")
                .expectStatus().isOk()
                .expectBody().jsonPath("$.pagoTotalPendiente").isEqualTo(3909720);
    }

    @Test
    void postConCuentaAjenaEs403() {
        post("TC-118204", "P-3017", 10_000, "00460077120", null)
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.codigo").isEqualTo("CUENTA_NO_AUTORIZADA");
    }

    @Test
    void postEnCobroJuridicoEs422() {
        getEstado("TC-301557", "P-5562")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.pagoMinimoPendiente").isEqualTo(145600)
                .jsonPath("$.pagoTotalPendiente").isEqualTo(2015600);

        post("TC-301557", "P-5562", 145_600, "00470031288", null)
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.codigo").isEqualTo("TARJETA_EN_COBRO_JURIDICO");
    }

    @Test
    void postQueSuperaLaDeudaDevuelveElTotalVigente() {
        post("TC-118204", "P-3017", 3_909_721, "00451239908", null)
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.codigo").isEqualTo("PAGO_EXCEDE_DEUDA")
                .jsonPath("$.detalle.pagoTotalPendiente").isEqualTo(3909720);
    }

    @Test
    void postMenorAlMinimoEs422() {
        post("TC-118204", "P-3017", 9_999, "00451239908", null)
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.codigo").isEqualTo("MONTO_NO_PERMITIDO");
    }

    @Test
    void postEnBloqueadaEsPermitido() {
        post("TC-118377", "P-3017", 640_000, "00451239908", null)
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.estado").isEqualTo("APLICADO")
                .jsonPath("$.pagoTotalPendiente").isEqualTo(0)
                .jsonPath("$.situacion").isEqualTo("AL_DIA");
    }

    @Test
    void postEnCanceladaSoloPermiteElTotalExacto() {
        post("TC-118590", "P-3017", 10_000, "00451239908", null)
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.codigo").isEqualTo("PAGO_EXCEDE_DEUDA");

        post("TC-118590", "P-3017", 6_300, "00451239908", null)
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.monto").isEqualTo(6300)
                .jsonPath("$.pagoTotalPendiente").isEqualTo(0)
                .jsonPath("$.situacion").isEqualTo("AL_DIA");
    }

    @Test
    void postConDecimalEs400() {
        webTestClient.post()
                .uri("/v1/tarjetas/TC-118204/pagos")
                .header("X-Cliente-Id", "P-3017")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"cuentaOrigen\":\"00451239908\",\"monto\":500000.5}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.codigo").isEqualTo("DATOS_INVALIDOS")
                .jsonPath("$.campos[0].campo").isEqualTo("monto");
    }

    @Test
    void sinClienteEs401() {
        webTestClient.get()
                .uri("/v1/tarjetas/TC-118204/estado")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.codigo").isEqualTo("CLIENTE_NO_AUTENTICADO");
    }

    @Test
    void idempotenciaDevuelveElMismoPagoYNoDebitaDosVeces() {
        post("TC-118204", "P-3017", 10_000, "00451239908", "clave-1")
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.id").isEqualTo("PG-2026-0083001");

        post("TC-118204", "P-3017", 10_000, "00451239908", "clave-1")
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.id").isEqualTo("PG-2026-0083001");

        Long cantidad = databaseClient.sql(
                        "SELECT count(*) AS total FROM pago WHERE idempotency_key = 'clave-1'")
                .map((row, metadata) -> row.get("total", Long.class))
                .one()
                .block();
        assertThat(cantidad).isEqualTo(1L);

        post("TC-118204", "P-3017", 20_000, "00451239908", "clave-1")
                .expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.codigo").isEqualTo("IDEMPOTENCY_CONFLICT");
    }

    @Test
    void dosPagosGrandesSimultaneosNoDejanSaldoAFavor() {
        Mono<Integer> primero = Mono.fromCallable(() -> statusDePago(2_000_000))
                .subscribeOn(Schedulers.boundedElastic());
        Mono<Integer> segundo = Mono.fromCallable(() -> statusDePago(2_000_000))
                .subscribeOn(Schedulers.boundedElastic());

        List<Integer> estados = Flux.merge(primero, segundo).collectList().block();

        assertThat(estados).containsExactlyInAnyOrder(201, 422);
        getEstado("TC-118204", "P-3017")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.pagoTotalPendiente").isEqualTo(1909720)
                .jsonPath("$.cupoDisponible").isEqualTo(6090280);
    }

    @Test
    void pagarElMinimoSacaDeMoraDeInmediato() {
        post("TC-118204", "P-3017", 489_720, "00451239908", null)
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.pagoMinimoPendiente").isEqualTo(0)
                .jsonPath("$.situacion").isEqualTo("AL_DIA")
                .jsonPath("$.cupoDisponible").isEqualTo(4580000);
    }

    private int statusDePago(long monto) {
        return webTestClient.post()
                .uri("/v1/tarjetas/TC-118204/pagos")
                .header("X-Cliente-Id", "P-3017")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("cuentaOrigen", "00451239908", "monto", monto))
                .exchange()
                .expectBody(String.class)
                .returnResult()
                .getStatus()
                .value();
    }
}
