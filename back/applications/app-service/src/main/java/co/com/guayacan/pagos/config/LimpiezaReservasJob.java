package co.com.guayacan.pagos.config;

import co.com.guayacan.pagos.model.gateways.PagoRepository;
import co.com.guayacan.pagos.model.gateways.RelojPort;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;

/**
 * Red de seguridad para reservas huérfanas. La validación de capacidad ya
 * ignora las reservas vencidas; este job solo las deja en estado terminal.
 */
@Component
public class LimpiezaReservasJob {

    private final PagoRepository pagoRepository;
    private final RelojPort reloj;

    public LimpiezaReservasJob(PagoRepository pagoRepository, RelojPort reloj) {
        this.pagoRepository = pagoRepository;
        this.reloj = reloj;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void iniciar() {
        Flux.interval(Duration.ZERO, Duration.ofSeconds(30))
                .onBackpressureDrop()
                .flatMap(ignorado -> pagoRepository.liberarReservasVencidas(reloj.ahora()))
                .subscribe();
    }
}
