package co.com.guayacan.pagos.config;

import co.com.guayacan.pagos.model.gateways.RelojPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * El enunciado fija los datos al 2026-12-16T15:00:00Z. Para que los ejemplos
 * del contrato sean reproducibles, por defecto el reloj se fija a ese instante.
 * En tiempo real se usa app.reloj.modo=sistema.
 */
@Component
public class RelojSistema implements RelojPort {

    private final boolean fijo;
    private final Instant instanteFijo;

    public RelojSistema(
            @Value("${app.reloj.modo:fijo}") String modo,
            @Value("${app.reloj.instante:2026-12-16T15:00:00Z}") String instante) {
        this.fijo = !"sistema".equalsIgnoreCase(modo);
        this.instanteFijo = Instant.parse(instante);
    }

    @Override
    public Instant ahora() {
        return fijo ? instanteFijo : Instant.now();
    }
}
