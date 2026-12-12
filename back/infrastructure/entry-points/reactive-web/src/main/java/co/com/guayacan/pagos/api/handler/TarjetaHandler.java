package co.com.guayacan.pagos.api.handler;

import co.com.guayacan.pagos.api.dto.PagoRequest;
import co.com.guayacan.pagos.api.mapper.PagoMapper;
import co.com.guayacan.pagos.api.validador.ValidadorPago;
import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.usecase.consultarestadotarjeta.ConsultarEstadoTarjetaUseCase;
import co.com.guayacan.pagos.usecase.registrarpago.ComandoRegistrarPago;
import co.com.guayacan.pagos.usecase.registrarpago.RegistrarPagoUseCase;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

@Component
public class TarjetaHandler {

    private final ConsultarEstadoTarjetaUseCase consultarEstado;
    private final RegistrarPagoUseCase registrarPago;
    private final ValidadorPago validador;

    public TarjetaHandler(
            ConsultarEstadoTarjetaUseCase consultarEstado,
            RegistrarPagoUseCase registrarPago,
            ValidadorPago validador) {
        this.consultarEstado = consultarEstado;
        this.registrarPago = registrarPago;
        this.validador = validador;
    }

    public Mono<ServerResponse> estado(ServerRequest request) {
        return Mono.defer(() -> {
            String clienteId = validador.clienteId(request);
            String tarjetaId = request.pathVariable("tarjetaId");
            return consultarEstado.ejecutar(tarjetaId, clienteId)
                    .map(PagoMapper::estado)
                    .flatMap(body -> ServerResponse.ok()
                            .contentType(MediaType.APPLICATION_JSON)
                            .bodyValue(body));
        });
    }

    public Mono<ServerResponse> pagar(ServerRequest request) {
        return Mono.defer(() -> {
            String clienteId = validador.clienteId(request);
            String tarjetaId = request.pathVariable("tarjetaId");
            String idempotencyKey = request.headers().firstHeader("Idempotency-Key");

            return request.bodyToMono(PagoRequest.class)
                    .switchIfEmpty(Mono.error(new ErrorNegocio(
                            CodigoError.DATOS_INVALIDOS,
                            "El cuerpo de la solicitud es obligatorio")))
                    .flatMap(body -> {
                        ComandoRegistrarPago comando =
                                validador.comando(tarjetaId, clienteId, body, idempotencyKey);
                        return registrarPago.ejecutar(comando);
                    })
                    .map(PagoMapper::pago)
                    .flatMap(body -> ServerResponse.status(HttpStatus.CREATED)
                            .contentType(MediaType.APPLICATION_JSON)
                            .bodyValue(body));
        });
    }
}
