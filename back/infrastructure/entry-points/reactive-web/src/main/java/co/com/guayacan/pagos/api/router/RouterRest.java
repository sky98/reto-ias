package co.com.guayacan.pagos.api.router;

import co.com.guayacan.pagos.api.error.ApiExceptionHandler;
import co.com.guayacan.pagos.api.handler.TarjetaHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.ServerResponse;

import static org.springframework.web.reactive.function.server.RequestPredicates.GET;
import static org.springframework.web.reactive.function.server.RequestPredicates.POST;
import static org.springframework.web.reactive.function.server.RouterFunctions.route;

@Configuration
public class RouterRest {

    @Bean
    public RouterFunction<ServerResponse> tarjetasRouter(
            TarjetaHandler handler, ApiExceptionHandler errorHandler) {
        return route(GET("/v1/tarjetas/{tarjetaId}/estado"), handler::estado)
                .andRoute(POST("/v1/tarjetas/{tarjetaId}/pagos"), handler::pagar)
                .filter((request, next) -> next.handle(request).onErrorResume(errorHandler::handle));
    }
}
