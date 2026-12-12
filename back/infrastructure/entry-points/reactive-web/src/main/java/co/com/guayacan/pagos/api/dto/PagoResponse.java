package co.com.guayacan.pagos.api.dto;

public record PagoResponse(
        String id,
        String estado,
        long monto,
        String cuentaOrigen,
        String recibidoEn,
        ImputacionResponse imputacion,
        long pagoMinimoPendiente,
        long pagoTotalPendiente,
        String situacion,
        long cupoDisponible) {
}
