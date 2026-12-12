package co.com.guayacan.pagos.model.gateways;

import reactor.core.publisher.Mono;

public interface CoreDepositosPort {

    Mono<ResultadoDebito> debitar(String cuentaOrigen, long monto);
}
