package co.com.guayacan.pagos.core;

import co.com.guayacan.pagos.model.gateways.CoreDepositosPort;
import co.com.guayacan.pagos.model.gateways.ResultadoDebito;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Core de depósitos simulado. En producción sería un adaptador HTTP/mensajería
 * real; aquí la demora modela el débito y la cuenta ...917 no tiene fondos.
 */
@Component
public class CoreDepositosSimulado implements CoreDepositosPort {

    private final long delayMs;
    private final String cuentaSinFondos;

    public CoreDepositosSimulado(
            @Value("${app.core.delay-ms:300}") long delayMs,
            @Value("${app.core.cuenta-sin-fondos:00451239917}") String cuentaSinFondos) {
        this.delayMs = delayMs;
        this.cuentaSinFondos = cuentaSinFondos;
    }

    @Override
    public Mono<ResultadoDebito> debitar(String cuentaOrigen, long monto) {
        return Mono.delay(Duration.ofMillis(delayMs))
                .map(ignorado -> cuentaSinFondos.equals(cuentaOrigen)
                        ? ResultadoDebito.FONDOS_INSUFICIENTES
                        : ResultadoDebito.APROBADO);
    }
}
