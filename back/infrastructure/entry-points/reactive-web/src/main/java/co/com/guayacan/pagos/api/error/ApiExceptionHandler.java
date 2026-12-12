package co.com.guayacan.pagos.api.error;

import co.com.guayacan.pagos.api.dto.CampoErrorResponse;
import co.com.guayacan.pagos.api.dto.ErrorResponse;
import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

@Component
public class ApiExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public Mono<ServerResponse> handle(Throwable error) {
        if (error instanceof ErrorNegocio negocio) {
            return respuesta(
                    status(negocio.getCodigo()),
                    new ErrorResponse(
                            negocio.getCodigo().name(),
                            negocio.getMessage(),
                            negocio.getCampos().stream()
                                    .map(campo -> new CampoErrorResponse(campo.campo(), campo.mensaje()))
                                    .toList(),
                            negocio.getDetalle()));
        }
        if (error instanceof ServerWebInputException || error instanceof DecodingException) {
            return respuesta(
                    HttpStatus.BAD_REQUEST,
                    new ErrorResponse(
                            CodigoError.DATOS_INVALIDOS.name(),
                            "La solicitud no es válida",
                            List.of(),
                            Map.of()));
        }
        if (error instanceof TimeoutException) {
            return respuesta(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    new ErrorResponse(
                            CodigoError.CORE_NO_DISPONIBLE.name(),
                            "El core de depósitos no respondió a tiempo",
                            List.of(),
                            Map.of()));
        }
        LOG.error("Error no controlado procesando la solicitud", error);
        return respuesta(
                HttpStatus.INTERNAL_SERVER_ERROR,
                new ErrorResponse(
                        CodigoError.ERROR_INTERNO.name(),
                        "Ocurrió un error inesperado",
                        List.of(),
                        Map.of()));
    }

    private Mono<ServerResponse> respuesta(HttpStatus status, ErrorResponse body) {
        return ServerResponse.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body);
    }

    private HttpStatus status(CodigoError codigo) {
        return switch (codigo) {
            case DATOS_INVALIDOS -> HttpStatus.BAD_REQUEST;
            case CLIENTE_NO_AUTENTICADO -> HttpStatus.UNAUTHORIZED;
            case TARJETA_NO_AUTORIZADA, CUENTA_NO_AUTORIZADA -> HttpStatus.FORBIDDEN;
            case TARJETA_EN_COBRO_JURIDICO,
                 MONTO_NO_PERMITIDO,
                 PAGO_EXCEDE_DEUDA,
                 FONDOS_INSUFICIENTES -> HttpStatus.UNPROCESSABLE_ENTITY;
            case PAGO_EN_PROCESO, IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
            case CORE_NO_DISPONIBLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case ERROR_INTERNO -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
