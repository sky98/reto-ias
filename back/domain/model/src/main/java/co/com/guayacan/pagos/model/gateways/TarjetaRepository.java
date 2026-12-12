package co.com.guayacan.pagos.model.gateways;

import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import reactor.core.publisher.Mono;

public interface TarjetaRepository {

    Mono<Tarjeta> buscarPorIdYCliente(String tarjetaId, String clienteId);
}
