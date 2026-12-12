package co.com.guayacan.pagos.config;

import co.com.guayacan.pagos.model.pago.ConfiguracionPago;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ConfiguracionPagoConfig {

    @Bean
    public ConfiguracionPago configuracionPago(
            @Value("${app.core.timeout-ms:6000}") long timeoutCoreMs,
            @Value("${app.pago.lease-seconds:60}") long leaseSegundos) {
        return new ConfiguracionPago(timeoutCoreMs, leaseSegundos);
    }
}
