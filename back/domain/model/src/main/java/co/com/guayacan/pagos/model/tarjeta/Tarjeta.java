package co.com.guayacan.pagos.model.tarjeta;

import java.time.LocalDate;

public record Tarjeta(
        String id,
        String clienteId,
        String numeroUltimos4,
        String franquicia,
        EstadoTarjeta estado,
        long cupoTotal,
        long interesMora,
        long cuotaManejo,
        long interesCorriente,
        long capitalFacturado,
        long capitalNoFacturado,
        LocalDate fechaCorte,
        LocalDate fechaLimitePago) {
}
