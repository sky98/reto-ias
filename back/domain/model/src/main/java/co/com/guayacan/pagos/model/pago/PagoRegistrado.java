package co.com.guayacan.pagos.model.pago;

import co.com.guayacan.pagos.model.tarjeta.Imputacion;
import co.com.guayacan.pagos.model.tarjeta.Situacion;

import java.time.Instant;

public record PagoRegistrado(
        String id,
        String estado,
        long monto,
        String cuentaOrigen,
        Instant recibidoEn,
        Imputacion imputacion,
        long pagoMinimoPendiente,
        long pagoTotalPendiente,
        Situacion situacion,
        long cupoDisponible) {
}
