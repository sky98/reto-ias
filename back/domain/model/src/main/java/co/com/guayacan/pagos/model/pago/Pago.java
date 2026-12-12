package co.com.guayacan.pagos.model.pago;

import java.time.Instant;

public record Pago(
        String id,
        String tarjetaId,
        String cuentaOrigenUltimos4,
        String cuentaOrigenHash,
        long monto,
        EstadoPago estado,
        Canal canal,
        Instant recibidoEn,
        Instant creadoEn,
        Instant expiraEn,
        String idempotencyKey,
        String payloadHash,
        String motivo) {
}
