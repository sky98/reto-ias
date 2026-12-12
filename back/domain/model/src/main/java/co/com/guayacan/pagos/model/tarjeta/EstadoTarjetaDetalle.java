package co.com.guayacan.pagos.model.tarjeta;

import java.time.LocalDate;

public record EstadoTarjetaDetalle(
        Tarjeta tarjeta,
        LocalDate fechaCorte,
        LocalDate fechaLimitePago,
        Situacion situacion,
        Pendiente pendiente,
        long pagoMinimoPendiente,
        long pagoTotalPendiente,
        long cupoDisponible) {
}
