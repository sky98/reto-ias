package co.com.guayacan.pagos.usecase.registrarpago;

import co.com.guayacan.pagos.model.comun.Hash;
import co.com.guayacan.pagos.model.error.CampoError;
import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.model.gateways.CoreDepositosPort;
import co.com.guayacan.pagos.model.gateways.CuentaCatalogoPort;
import co.com.guayacan.pagos.model.gateways.PagoRepository;
import co.com.guayacan.pagos.model.gateways.RelojPort;
import co.com.guayacan.pagos.model.gateways.ResultadoDebito;
import co.com.guayacan.pagos.model.gateways.TarjetaRepository;
import co.com.guayacan.pagos.model.pago.ConfiguracionPago;
import co.com.guayacan.pagos.model.pago.EstadoPago;
import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.pago.PagoRegistrado;
import co.com.guayacan.pagos.model.pago.ReservaPago;
import co.com.guayacan.pagos.model.pago.ReservaResultado;
import co.com.guayacan.pagos.model.politica.PoliticaDePago;
import co.com.guayacan.pagos.model.tarjeta.EstadoTarjeta;
import co.com.guayacan.pagos.model.tarjeta.Imputacion;
import co.com.guayacan.pagos.model.tarjeta.Pendiente;
import co.com.guayacan.pagos.model.tarjeta.Situacion;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

public class RegistrarPagoUseCase {

    private final TarjetaRepository tarjetaRepository;
    private final PagoRepository pagoRepository;
    private final CuentaCatalogoPort cuentaCatalogo;
    private final CoreDepositosPort coreDepositos;
    private final RelojPort reloj;
    private final ConfiguracionPago configuracion;

    public RegistrarPagoUseCase(
            TarjetaRepository tarjetaRepository,
            PagoRepository pagoRepository,
            CuentaCatalogoPort cuentaCatalogo,
            CoreDepositosPort coreDepositos,
            RelojPort reloj,
            ConfiguracionPago configuracion) {
        this.tarjetaRepository = tarjetaRepository;
        this.pagoRepository = pagoRepository;
        this.cuentaCatalogo = cuentaCatalogo;
        this.coreDepositos = coreDepositos;
        this.reloj = reloj;
        this.configuracion = configuracion;
    }

    public Mono<PagoRegistrado> ejecutar(ComandoRegistrarPago comando) {
        return tarjetaRepository.buscarPorIdYCliente(comando.tarjetaId(), comando.clienteId())
                .switchIfEmpty(Mono.error(new ErrorNegocio(
                        CodigoError.TARJETA_NO_AUTORIZADA,
                        "La tarjeta no existe o no pertenece al cliente")))
                .flatMap(tarjeta -> autorizarYReservar(tarjeta, comando));
    }

    private Mono<PagoRegistrado> autorizarYReservar(Tarjeta tarjeta, ComandoRegistrarPago comando) {
        if (!cuentaCatalogo.pertenece(comando.clienteId(), comando.cuentaOrigen())) {
            return Mono.error(new ErrorNegocio(
                    CodigoError.CUENTA_NO_AUTORIZADA,
                    "La cuenta de origen no pertenece al cliente"));
        }
        if (tarjeta.estado() == EstadoTarjeta.COBRO_JURIDICO) {
            return Mono.error(new ErrorNegocio(
                    CodigoError.TARJETA_EN_COBRO_JURIDICO,
                    "La tarjeta está en cobro jurídico y solo se paga en oficina"));
        }

        Instant ahora = reloj.ahora();
        String cuentaHash = Hash.sha256(comando.cuentaOrigen());
        String payloadHash = Hash.sha256(
                tarjeta.id() + "|" + cuentaHash + "|" + comando.monto());
        ReservaPago reserva = new ReservaPago(
                tarjeta.id(),
                comando.monto(),
                Hash.ultimos4(comando.cuentaOrigen()),
                cuentaHash,
                comando.idempotencyKey(),
                payloadHash,
                ahora,
                configuracion.expiracion(ahora));

        return pagoRepository.reservar(reserva)
                .flatMap(resultado -> manejarResultado(tarjeta, comando, resultado));
    }

    private Mono<PagoRegistrado> manejarResultado(
            Tarjeta tarjeta, ComandoRegistrarPago comando, ReservaResultado resultado) {
        if (resultado instanceof ReservaResultado.Reservado reservado) {
            return debitarYConfirmar(tarjeta, comando, reservado.pago());
        }
        if (resultado instanceof ReservaResultado.Replay replay) {
            return construirRespuesta(tarjeta, replay.pago());
        }
        if (resultado instanceof ReservaResultado.EnProceso) {
            return Mono.error(new ErrorNegocio(
                    CodigoError.PAGO_EN_PROCESO,
                    "Ya hay un pago con esta clave en proceso"));
        }
        if (resultado instanceof ReservaResultado.Conflicto) {
            return Mono.error(new ErrorNegocio(
                    CodigoError.IDEMPOTENCY_CONFLICT,
                    "La clave de idempotencia ya fue usada con otros datos"));
        }
        ReservaResultado.Rechazado rechazado = (ReservaResultado.Rechazado) resultado;
        throw errorDeRechazo(rechazado);
    }

    private Mono<PagoRegistrado> debitarYConfirmar(
            Tarjeta tarjeta, ComandoRegistrarPago comando, Pago pago) {
        return coreDepositos.debitar(comando.cuentaOrigen(), comando.monto())
                .timeout(Duration.ofMillis(configuracion.timeoutCoreMs()))
                .onErrorResume(TimeoutException.class, error -> pagoRepository
                        .confirmar(pago.id(), false, reloj.ahora(), "TIMEOUT_CORE")
                        .then(Mono.error(new ErrorNegocio(
                                CodigoError.CORE_NO_DISPONIBLE,
                                "El core de depósitos no respondió a tiempo"))))
                .flatMap(resultado -> pagoRepository.confirmar(
                        pago.id(),
                        resultado == ResultadoDebito.APROBADO,
                        reloj.ahora(),
                        resultado == ResultadoDebito.APROBADO ? null : "FONDOS_INSUFICIENTES"))
                .flatMap(confirmado -> {
                    if (confirmado.estado() == EstadoPago.RECHAZADO) {
                        return Mono.error(new ErrorNegocio(
                                CodigoError.FONDOS_INSUFICIENTES,
                                "El core de depósitos rechazó el débito por fondos insuficientes"));
                    }
                    return construirRespuesta(tarjeta, confirmado);
                });
    }

    private Mono<PagoRegistrado> construirRespuesta(Tarjeta tarjeta, Pago pago) {
        return pagoRepository
                .aplicadosPostCorte(tarjeta.id(), PoliticaDePago.finDiaColombia(tarjeta.fechaCorte()))
                .collectList()
                .map(pagos -> respuesta(tarjeta, pago, pagos));
    }

    private PagoRegistrado respuesta(Tarjeta tarjeta, Pago pago, List<Pago> pagos) {
        List<Pago> ordenados = pagos.stream()
                .sorted(Comparator.comparing(Pago::recibidoEn).thenComparing(Pago::id))
                .toList();

        Pendiente pendiente = Pendiente.desde(tarjeta);
        Imputacion imputacion = Imputacion.cero();
        for (Pago aplicado : ordenados) {
            Imputacion parcial = PoliticaDePago.imputar(pendiente, aplicado.monto());
            if (aplicado.id().equals(pago.id())) {
                imputacion = parcial;
            }
            pendiente = pendiente.menos(parcial);
        }

        Situacion situacion = PoliticaDePago.situacion(
                reloj.ahora(), tarjeta.fechaLimitePago(), pendiente.pagoMinimo());

        return new PagoRegistrado(
                pago.id(),
                "APLICADO",
                pago.monto(),
                "XXXXXXX" + pago.cuentaOrigenUltimos4(),
                pago.recibidoEn(),
                imputacion,
                pendiente.pagoMinimo(),
                pendiente.pagoTotal(),
                situacion,
                PoliticaDePago.cupoDisponible(tarjeta, pendiente, situacion));
    }

    private ErrorNegocio errorDeRechazo(ReservaResultado.Rechazado rechazado) {
        return switch (rechazado.codigo()) {
            case PAGO_EXCEDE_DEUDA -> new ErrorNegocio(
                    CodigoError.PAGO_EXCEDE_DEUDA,
                    "El monto supera el pago total pendiente",
                    List.of(new CampoError("monto", "No puede superar el pago total pendiente")),
                    Map.of("pagoTotalPendiente", rechazado.pagoTotalPendiente()));
            case MONTO_NO_PERMITIDO -> new ErrorNegocio(
                    CodigoError.MONTO_NO_PERMITIDO,
                    "El monto no cumple las reglas del pago",
                    List.of(new CampoError("monto", "El monto mínimo es 10.000")));
            case FONDOS_INSUFICIENTES -> new ErrorNegocio(
                    CodigoError.FONDOS_INSUFICIENTES,
                    "El core de depósitos rechazó el débito por fondos insuficientes");
            case CORE_NO_DISPONIBLE -> new ErrorNegocio(
                    CodigoError.CORE_NO_DISPONIBLE,
                    "El core de depósitos no respondió a tiempo");
            default -> new ErrorNegocio(
                    CodigoError.PAGO_EN_PROCESO,
                    "La reserva anterior expiró o sigue en proceso");
        };
    }
}
