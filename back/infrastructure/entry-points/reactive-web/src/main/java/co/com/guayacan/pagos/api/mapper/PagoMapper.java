package co.com.guayacan.pagos.api.mapper;

import co.com.guayacan.pagos.api.dto.EstadoTarjetaResponse;
import co.com.guayacan.pagos.api.dto.ImputacionResponse;
import co.com.guayacan.pagos.api.dto.PagoResponse;
import co.com.guayacan.pagos.api.dto.PendienteResponse;
import co.com.guayacan.pagos.api.dto.TarjetaResponse;
import co.com.guayacan.pagos.model.pago.PagoRegistrado;
import co.com.guayacan.pagos.model.tarjeta.EstadoTarjetaDetalle;
import co.com.guayacan.pagos.model.tarjeta.Imputacion;
import co.com.guayacan.pagos.model.tarjeta.Pendiente;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;

import java.time.temporal.ChronoUnit;

public final class PagoMapper {

    private PagoMapper() {
    }

    public static EstadoTarjetaResponse estado(EstadoTarjetaDetalle detalle) {
        Tarjeta tarjeta = detalle.tarjeta();
        Pendiente pendiente = detalle.pendiente();
        return new EstadoTarjetaResponse(
                new TarjetaResponse(
                        tarjeta.id(),
                        "XXXXXXXXXXXX" + tarjeta.numeroUltimos4(),
                        tarjeta.franquicia(),
                        tarjeta.estado().name()),
                detalle.fechaCorte().toString(),
                detalle.fechaLimitePago().toString(),
                detalle.situacion().name(),
                new PendienteResponse(
                        pendiente.interesMora(),
                        pendiente.cuotaManejo(),
                        pendiente.interesCorriente(),
                        pendiente.capitalFacturado(),
                        pendiente.capitalNoFacturado()),
                detalle.pagoMinimoPendiente(),
                detalle.pagoTotalPendiente(),
                detalle.cupoDisponible());
    }

    public static PagoResponse pago(PagoRegistrado registrado) {
        Imputacion imputacion = registrado.imputacion() == null
                ? Imputacion.cero()
                : registrado.imputacion();
        return new PagoResponse(
                registrado.id(),
                registrado.estado(),
                registrado.monto(),
                registrado.cuentaOrigen(),
                registrado.recibidoEn().truncatedTo(ChronoUnit.SECONDS).toString(),
                new ImputacionResponse(
                        imputacion.interesMora(),
                        imputacion.cuotaManejo(),
                        imputacion.interesCorriente(),
                        imputacion.capitalFacturado(),
                        imputacion.capitalNoFacturado()),
                registrado.pagoMinimoPendiente(),
                registrado.pagoTotalPendiente(),
                registrado.situacion().name(),
                registrado.cupoDisponible());
    }
}
