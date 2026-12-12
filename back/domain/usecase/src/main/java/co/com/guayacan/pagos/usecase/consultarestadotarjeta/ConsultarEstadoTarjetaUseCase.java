package co.com.guayacan.pagos.usecase.consultarestadotarjeta;

import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.model.gateways.PagoRepository;
import co.com.guayacan.pagos.model.gateways.RelojPort;
import co.com.guayacan.pagos.model.gateways.TarjetaRepository;
import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.politica.PoliticaDePago;
import co.com.guayacan.pagos.model.tarjeta.EstadoTarjetaDetalle;
import co.com.guayacan.pagos.model.tarjeta.Pendiente;
import co.com.guayacan.pagos.model.tarjeta.Situacion;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import reactor.core.publisher.Mono;

import java.util.List;

public class ConsultarEstadoTarjetaUseCase {

    private final TarjetaRepository tarjetaRepository;
    private final PagoRepository pagoRepository;
    private final RelojPort reloj;

    public ConsultarEstadoTarjetaUseCase(
            TarjetaRepository tarjetaRepository,
            PagoRepository pagoRepository,
            RelojPort reloj) {
        this.tarjetaRepository = tarjetaRepository;
        this.pagoRepository = pagoRepository;
        this.reloj = reloj;
    }

    public Mono<EstadoTarjetaDetalle> ejecutar(String tarjetaId, String clienteId) {
        return tarjetaRepository.buscarPorIdYCliente(tarjetaId, clienteId)
                .switchIfEmpty(Mono.error(new ErrorNegocio(
                        CodigoError.TARJETA_NO_AUTORIZADA,
                        "La tarjeta no existe o no pertenece al cliente")))
                .flatMap(tarjeta -> pagoRepository
                        .aplicadosPostCorte(tarjeta.id(), PoliticaDePago.finDiaColombia(tarjeta.fechaCorte()))
                        .collectList()
                        .map(pagos -> detalle(tarjeta, pagos)));
    }

    private EstadoTarjetaDetalle detalle(Tarjeta tarjeta, List<Pago> pagos) {
        Pendiente pendiente = PoliticaDePago.pendiente(tarjeta, pagos);
        Situacion situacion = PoliticaDePago.situacion(
                reloj.ahora(), tarjeta.fechaLimitePago(), pendiente.pagoMinimo());
        return new EstadoTarjetaDetalle(
                tarjeta,
                tarjeta.fechaCorte(),
                tarjeta.fechaLimitePago(),
                situacion,
                pendiente,
                pendiente.pagoMinimo(),
                pendiente.pagoTotal(),
                PoliticaDePago.cupoDisponible(tarjeta, pendiente, situacion));
    }
}
