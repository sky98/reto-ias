package co.com.guayacan.pagos.r2dbc.mapper;

import co.com.guayacan.pagos.model.pago.Canal;
import co.com.guayacan.pagos.model.pago.EstadoPago;
import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.tarjeta.EstadoTarjeta;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import io.r2dbc.spi.Row;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public final class R2dbcMappers {

    private R2dbcMappers() {
    }

    public static Tarjeta tarjeta(Row row) {
        return new Tarjeta(
                row.get("id", String.class),
                row.get("cliente_id", String.class),
                row.get("numero_ultimos4", String.class),
                row.get("franquicia", String.class),
                EstadoTarjeta.valueOf(row.get("estado", String.class)),
                valor(row.get("cupo_total", Long.class)),
                valor(row.get("interes_mora", Long.class)),
                valor(row.get("cuota_manejo", Long.class)),
                valor(row.get("interes_corriente", Long.class)),
                valor(row.get("capital_facturado", Long.class)),
                valor(row.get("capital_no_facturado", Long.class)),
                row.get("fecha_corte", LocalDate.class),
                row.get("fecha_limite_pago", LocalDate.class));
    }

    public static Pago pago(Row row) {
        return new Pago(
                row.get("id", String.class),
                row.get("tarjeta_id", String.class),
                row.get("cuenta_origen_ultimos4", String.class),
                row.get("cuenta_origen_hash", String.class),
                valor(row.get("monto", Long.class)),
                EstadoPago.valueOf(row.get("estado", String.class)),
                Canal.valueOf(row.get("canal", String.class)),
                instante(row.get("recibido_en", OffsetDateTime.class)),
                instante(row.get("creado_en", OffsetDateTime.class)),
                instante(row.get("expira_en", OffsetDateTime.class)),
                row.get("idempotency_key", String.class),
                row.get("payload_hash", String.class),
                row.get("motivo", String.class));
    }

    private static long valor(Long valor) {
        return valor == null ? 0L : valor;
    }

    private static Instant instante(OffsetDateTime valor) {
        return valor == null ? null : valor.toInstant();
    }
}
