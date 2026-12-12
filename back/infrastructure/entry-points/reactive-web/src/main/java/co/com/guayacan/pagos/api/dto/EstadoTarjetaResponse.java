package co.com.guayacan.pagos.api.dto;

public record EstadoTarjetaResponse(
        TarjetaResponse tarjeta,
        String fechaCorte,
        String fechaLimitePago,
        String situacion,
        PendienteResponse pendiente,
        long pagoMinimoPendiente,
        long pagoTotalPendiente,
        long cupoDisponible) {
}
