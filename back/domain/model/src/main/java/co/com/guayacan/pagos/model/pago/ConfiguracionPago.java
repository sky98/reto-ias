package co.com.guayacan.pagos.model.pago;

import java.time.Instant;

public record ConfiguracionPago(long timeoutCoreMs, long leaseSegundos) {

    public Instant expiracion(Instant ahora) {
        return ahora.plusSeconds(leaseSegundos);
    }
}
