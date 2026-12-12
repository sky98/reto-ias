package co.com.guayacan.pagos.model.pago;

import java.time.Instant;

/**
 * Intención de pago que se aparta antes de llamar al core. El adaptador la
 * convierte en un pago PENDIENTE dentro de una transacción corta.
 */
public record ReservaPago(
        String tarjetaId,
        long monto,
        String cuentaOrigenUltimos4,
        String cuentaOrigenHash,
        String idempotencyKey,
        String payloadHash,
        Instant ahora,
        Instant expiraEn) {
}
