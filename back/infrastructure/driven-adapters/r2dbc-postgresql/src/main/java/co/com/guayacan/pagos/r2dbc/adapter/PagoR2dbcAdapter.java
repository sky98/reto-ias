package co.com.guayacan.pagos.r2dbc.adapter;

import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.model.gateways.PagoRepository;
import co.com.guayacan.pagos.model.pago.EstadoPago;
import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.pago.ReservaPago;
import co.com.guayacan.pagos.model.pago.ReservaResultado;
import co.com.guayacan.pagos.model.politica.PoliticaDePago;
import co.com.guayacan.pagos.model.tarjeta.Pendiente;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import co.com.guayacan.pagos.r2dbc.mapper.R2dbcMappers;
import io.r2dbc.spi.R2dbcException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

@Repository
public class PagoR2dbcAdapter implements PagoRepository {

    private static final String COLUMNAS = """
            id, tarjeta_id, cuenta_origen_ultimos4, cuenta_origen_hash, monto, estado,
            canal, recibido_en, creado_en, expira_en, idempotency_key, payload_hash, motivo
            """;

    private static final String SELECT_TARJETA_FOR_UPDATE = """
            SELECT id, cliente_id, numero_ultimos4, franquicia, estado, cupo_total,
                   interes_mora, cuota_manejo, interes_corriente, capital_facturado,
                   capital_no_facturado, fecha_corte, fecha_limite_pago
            FROM tarjeta
            WHERE id = :id
            FOR UPDATE
            """;

    private static final String SELECT_PAGOS_VIGENTES = """
            SELECT %s
            FROM pago
            WHERE tarjeta_id = :tarjetaId
              AND (
                    (estado = 'APLICADO' AND recibido_en >= :desdeCorte)
                 OR (estado = 'PENDIENTE' AND expira_en > :ahora)
              )
            ORDER BY recibido_en, id
            """.formatted(COLUMNAS);

    private static final String INSERT = """
            INSERT INTO pago (id, tarjeta_id, cuenta_origen_ultimos4, cuenta_origen_hash, monto,
                              estado, canal, recibido_en, creado_en, expira_en,
                              idempotency_key, payload_hash)
            VALUES (:id, :tarjetaId, :ultimos4, :cuentaHash, :monto,
                    'PENDIENTE', 'WEB', :ahora, :ahora, :expira,
                    :idempotencyKey, :payloadHash)
            """;

    private static final String UPDATE_CONFIRMAR = """
            UPDATE pago
            SET estado = :estado,
                recibido_en = :ahora,
                expira_en = NULL,
                motivo = :motivo
            WHERE id = :id
            """;

    private static final String UPDATE_VENCIDAS = """
            UPDATE pago
            SET estado = 'RECHAZADO',
                motivo = 'RESERVA_EXPIRADA',
                expira_en = NULL
            WHERE estado = 'PENDIENTE'
              AND expira_en <= :ahora
            """;

    private final DatabaseClient databaseClient;
    private final TransactionalOperator transactionalOperator;

    public PagoR2dbcAdapter(DatabaseClient databaseClient, TransactionalOperator transactionalOperator) {
        this.databaseClient = databaseClient;
        this.transactionalOperator = transactionalOperator;
    }

    @Override
    public Mono<ReservaResultado> reservar(ReservaPago reserva) {
        return transactionalOperator.execute(status -> reservarEnTransaccion(reserva))
                .single()
                .onErrorResume(DataIntegrityViolationException.class, error -> {
                    if (!esViolacionUnica(error) || reserva.idempotencyKey() == null) {
                        return Mono.error(error);
                    }
                    return buscarPorIdempotencyKey(reserva.tarjetaId(), reserva.idempotencyKey())
                            .map(existente -> comparar(existente, reserva))
                            .switchIfEmpty(Mono.error(error));
                });
    }

    private Mono<ReservaResultado> reservarEnTransaccion(ReservaPago reserva) {
        Mono<ReservaResultado> existente = reserva.idempotencyKey() == null
                ? Mono.empty()
                : buscarPorIdempotencyKey(reserva.tarjetaId(), reserva.idempotencyKey())
                        .map(pago -> comparar(pago, reserva));

        return existente
                .switchIfEmpty(Mono.defer(() -> bloquearYReservar(reserva)));
    }

    private Mono<ReservaResultado> bloquearYReservar(ReservaPago reserva) {
        return databaseClient.sql(SELECT_TARJETA_FOR_UPDATE)
                .bind("id", reserva.tarjetaId())
                .map((row, metadata) -> R2dbcMappers.tarjeta(row))
                .one()
                .flatMap(tarjeta -> {
                    Instant desdeCorte = PoliticaDePago.finDiaColombia(tarjeta.fechaCorte());
                    return databaseClient.sql(SELECT_PAGOS_VIGENTES)
                            .bind("tarjetaId", tarjeta.id())
                            .bind("desdeCorte", OffsetDateTime.ofInstant(desdeCorte, ZoneOffset.UTC))
                            .bind("ahora", OffsetDateTime.ofInstant(reserva.ahora(), ZoneOffset.UTC))
                            .map((row, metadata) -> R2dbcMappers.pago(row))
                            .all()
                            .collectList()
                            .flatMap(pagos -> validarEInsertar(tarjeta, pagos, reserva));
                });
    }

    private Mono<ReservaResultado> validarEInsertar(
            Tarjeta tarjeta, List<Pago> pagos, ReservaPago reserva) {
        Pendiente pendiente = PoliticaDePago.pendiente(tarjeta, pagos);
        long totalVisible = pendiente.pagoTotal();
        long reservado = pagos.stream()
                .filter(pago -> pago.estado() == EstadoPago.PENDIENTE)
                .mapToLong(Pago::monto)
                .sum();
        long disponible = totalVisible - reservado;

        try {
            PoliticaDePago.validarMonto(reserva.monto(), totalVisible);
        } catch (ErrorNegocio error) {
            return Mono.just(new ReservaResultado.Rechazado(error.getCodigo(), totalVisible));
        }

        if (reserva.monto() > disponible) {
            return Mono.just(new ReservaResultado.Rechazado(
                    CodigoError.PAGO_EXCEDE_DEUDA, totalVisible));
        }

        return siguienteId().flatMap(id -> insertarPago(id, reserva));
    }

    private Mono<ReservaResultado> insertarPago(long secuencia, ReservaPago reserva) {
        String pagoId = "PG-2026-%07d".formatted(secuencia);

        DatabaseClient.GenericExecuteSpec sentencia = databaseClient.sql(INSERT)
                .bind("id", pagoId)
                .bind("tarjetaId", reserva.tarjetaId())
                .bind("ultimos4", reserva.cuentaOrigenUltimos4())
                .bind("cuentaHash", reserva.cuentaOrigenHash())
                .bind("monto", reserva.monto())
                .bind("ahora", OffsetDateTime.ofInstant(reserva.ahora(), ZoneOffset.UTC))
                .bind("expira", OffsetDateTime.ofInstant(reserva.expiraEn(), ZoneOffset.UTC))
                .bind("payloadHash", reserva.payloadHash());

        sentencia = reserva.idempotencyKey() == null
                ? sentencia.bindNull("idempotencyKey", String.class)
                : sentencia.bind("idempotencyKey", reserva.idempotencyKey());

        Pago pago = new Pago(
                pagoId,
                reserva.tarjetaId(),
                reserva.cuentaOrigenUltimos4(),
                reserva.cuentaOrigenHash(),
                reserva.monto(),
                EstadoPago.PENDIENTE,
                co.com.guayacan.pagos.model.pago.Canal.WEB,
                reserva.ahora(),
                reserva.ahora(),
                reserva.expiraEn(),
                reserva.idempotencyKey(),
                reserva.payloadHash(),
                null);

        return sentencia.fetch().rowsUpdated().thenReturn(new ReservaResultado.Reservado(pago));
    }

    @Override
    public Mono<Pago> confirmar(String pagoId, boolean aprobado, Instant ahora, String motivo) {
        return transactionalOperator.execute(status -> databaseClient.sql(
                        "SELECT " + COLUMNAS + " FROM pago WHERE id = :id FOR UPDATE")
                .bind("id", pagoId)
                .map((row, metadata) -> R2dbcMappers.pago(row))
                .one()
                .flatMap(pago -> {
                    if (pago.estado() != EstadoPago.PENDIENTE) {
                        return Mono.just(pago);
                    }
                    return databaseClient.sql("SELECT id FROM tarjeta WHERE id = :id FOR UPDATE")
                            .bind("id", pago.tarjetaId())
                            .map((row, metadata) -> row.get("id", String.class))
                            .one()
                            .then(actualizarConfirmacion(pago, aprobado, ahora, motivo));
                }))
                .single();
    }

    private Mono<Pago> actualizarConfirmacion(
            Pago pago, boolean aprobado, Instant ahora, String motivo) {
        EstadoPago estado = aprobado ? EstadoPago.APLICADO : EstadoPago.RECHAZADO;
        String motivoFinal = aprobado ? null : motivo;

        DatabaseClient.GenericExecuteSpec sentencia = databaseClient.sql(UPDATE_CONFIRMAR)
                .bind("estado", estado.name())
                .bind("ahora", OffsetDateTime.ofInstant(ahora, ZoneOffset.UTC))
                .bind("id", pago.id());

        sentencia = motivoFinal == null
                ? sentencia.bindNull("motivo", String.class)
                : sentencia.bind("motivo", motivoFinal);

        return sentencia.fetch().rowsUpdated().map(actualizadas -> new Pago(
                pago.id(),
                pago.tarjetaId(),
                pago.cuentaOrigenUltimos4(),
                pago.cuentaOrigenHash(),
                pago.monto(),
                estado,
                pago.canal(),
                ahora,
                pago.creadoEn(),
                null,
                pago.idempotencyKey(),
                pago.payloadHash(),
                motivoFinal));
    }

    @Override
    public Flux<Pago> aplicadosPostCorte(String tarjetaId, Instant desde) {
        return databaseClient.sql("SELECT " + COLUMNAS + """
                        FROM pago
                        WHERE tarjeta_id = :tarjetaId
                          AND estado = 'APLICADO'
                          AND recibido_en >= :desde
                        ORDER BY recibido_en, id
                        """)
                .bind("tarjetaId", tarjetaId)
                .bind("desde", OffsetDateTime.ofInstant(desde, ZoneOffset.UTC))
                .map((row, metadata) -> R2dbcMappers.pago(row))
                .all();
    }

    @Override
    public Mono<Pago> buscarPorIdempotencyKey(String tarjetaId, String idempotencyKey) {
        return databaseClient.sql("SELECT " + COLUMNAS + """
                        FROM pago
                        WHERE tarjeta_id = :tarjetaId
                          AND idempotency_key = :idempotencyKey
                        """)
                .bind("tarjetaId", tarjetaId)
                .bind("idempotencyKey", idempotencyKey)
                .map((row, metadata) -> R2dbcMappers.pago(row))
                .one();
    }

    @Override
    public Mono<Long> liberarReservasVencidas(Instant ahora) {
        return databaseClient.sql(UPDATE_VENCIDAS)
                .bind("ahora", OffsetDateTime.ofInstant(ahora, ZoneOffset.UTC))
                .fetch()
                .rowsUpdated();
    }

    private Mono<Long> siguienteId() {
        return databaseClient.sql("SELECT nextval('pago_id_seq') AS id")
                .map((row, metadata) -> row.get("id", Long.class))
                .one();
    }

    private ReservaResultado comparar(Pago existente, ReservaPago reserva) {
        if (!Objects.equals(existente.payloadHash(), reserva.payloadHash())) {
            return new ReservaResultado.Conflicto(existente);
        }
        return switch (existente.estado()) {
            case APLICADO -> new ReservaResultado.Replay(existente);
            case PENDIENTE -> new ReservaResultado.EnProceso(existente);
            case RECHAZADO -> new ReservaResultado.Rechazado(codigoSegunMotivo(existente.motivo()), 0L);
            case REVERSADO -> new ReservaResultado.Conflicto(existente);
        };
    }

    private CodigoError codigoSegunMotivo(String motivo) {
        if ("FONDOS_INSUFICIENTES".equals(motivo)) {
            return CodigoError.FONDOS_INSUFICIENTES;
        }
        if ("TIMEOUT_CORE".equals(motivo)) {
            return CodigoError.CORE_NO_DISPONIBLE;
        }
        return CodigoError.PAGO_EN_PROCESO;
    }

    private static boolean esViolacionUnica(Throwable error) {
        return Stream.iterate(error, Objects::nonNull, Throwable::getCause)
                .filter(R2dbcException.class::isInstance)
                .map(R2dbcException.class::cast)
                .anyMatch(excepcion -> "23505".equals(excepcion.getSqlState()));
    }
}
