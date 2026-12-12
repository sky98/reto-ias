package co.com.guayacan.pagos.model.gateways;

import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.pago.ReservaPago;
import co.com.guayacan.pagos.model.pago.ReservaResultado;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;

public interface PagoRepository {

    /**
     * Aparta la capacidad de la tarjeta e inserta el pago PENDIENTE.
     * La validación de monto y la idempotencia ocurren dentro de la transacción.
     */
    Mono<ReservaResultado> reservar(ReservaPago reserva);

    /**
     * Confirma o rechaza una reserva. Si se aprueba, el pago pasa a APLICADO y
     * se fija recibidoEn en el instante de confirmación.
     */
    Mono<Pago> confirmar(String pagoId, boolean aprobado, Instant ahora, String motivo);

    Flux<Pago> aplicadosPostCorte(String tarjetaId, Instant desde);

    Mono<Pago> buscarPorIdempotencyKey(String tarjetaId, String idempotencyKey);

    Mono<Long> liberarReservasVencidas(Instant ahora);
}
