package co.com.guayacan.pagos.model.politica;

import co.com.guayacan.pagos.model.error.CampoError;
import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.model.pago.EstadoPago;
import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.tarjeta.EstadoTarjeta;
import co.com.guayacan.pagos.model.tarjeta.Imputacion;
import co.com.guayacan.pagos.model.tarjeta.Pendiente;
import co.com.guayacan.pagos.model.tarjeta.Situacion;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class PoliticaDePago {

    public static final long MONTO_MINIMO = 10_000L;
    public static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

    private PoliticaDePago() {
    }

    /**
     * Fin del día de corte/deadline en Colombia, expresado en UTC.
     * El 30-nov termina a las 2026-12-01T05:00:00Z.
     */
    public static Instant finDiaColombia(LocalDate fecha) {
        return fecha.plusDays(1).atStartOfDay(ZONA_COLOMBIA).toInstant();
    }

    public static Pendiente pendiente(Tarjeta tarjeta, List<Pago> pagos) {
        Instant desde = finDiaColombia(tarjeta.fechaCorte());
        Pendiente pendiente = Pendiente.desde(tarjeta);
        List<Pago> aplicados = pagos.stream()
                .filter(pago -> pago.estado() == EstadoPago.APLICADO)
                .filter(pago -> !pago.recibidoEn().isBefore(desde))
                .sorted(Comparator.comparing(Pago::recibidoEn).thenComparing(Pago::id))
                .toList();
        for (Pago pago : aplicados) {
            pendiente = pendiente.menos(imputar(pendiente, pago.monto()));
        }
        return pendiente;
    }

    /**
     * Imputa un monto en el orden: mora, manejo, corriente, capital facturado,
     * capital no facturado. Un concepto se cubre completo antes de pasar al
     * siguiente.
     */
    public static Imputacion imputar(Pendiente pendiente, long monto) {
        long restante = monto;

        long mora = Math.min(restante, pendiente.interesMora());
        restante -= mora;

        long manejo = Math.min(restante, pendiente.cuotaManejo());
        restante -= manejo;

        long corriente = Math.min(restante, pendiente.interesCorriente());
        restante -= corriente;

        long facturado = Math.min(restante, pendiente.capitalFacturado());
        restante -= facturado;

        long noFacturado = Math.min(restante, pendiente.capitalNoFacturado());

        return new Imputacion(mora, manejo, corriente, facturado, noFacturado);
    }

    public static Situacion situacion(Instant ahora, LocalDate fechaLimitePago, long pagoMinimoPendiente) {
        boolean terminoElDia = LocalDate.ofInstant(ahora, ZONA_COLOMBIA).isAfter(fechaLimitePago);
        return terminoElDia && pagoMinimoPendiente > 0 ? Situacion.EN_MORA : Situacion.AL_DIA;
    }

    public static long cupoDisponible(Tarjeta tarjeta, Pendiente pendiente, Situacion situacion) {
        if (situacion == Situacion.EN_MORA || tarjeta.estado() != EstadoTarjeta.ACTIVA) {
            return 0L;
        }
        return Math.max(0L, tarjeta.cupoTotal() - pendiente.capitalPendiente());
    }

    /**
     * Reglas del monto contra el total visible (APLICADO). La capacidad
     * comprometida por reservas se valida aparte, en la transacción.
     */
    public static void validarMonto(long monto, long pagoTotalPendiente) {
        if (monto > pagoTotalPendiente) {
            throw new ErrorNegocio(
                    CodigoError.PAGO_EXCEDE_DEUDA,
                    "El monto supera el pago total pendiente",
                    List.of(new CampoError("monto", "No puede superar el pago total pendiente")),
                    Map.of("pagoTotalPendiente", pagoTotalPendiente));
        }
        if (pagoTotalPendiente < MONTO_MINIMO) {
            if (monto != pagoTotalPendiente) {
                throw new ErrorNegocio(
                        CodigoError.MONTO_NO_PERMITIDO,
                        "El monto debe ser exactamente el pago total pendiente",
                        List.of(new CampoError("monto",
                                "El total pendiente es menor a 10.000; debe pagar exactamente " + pagoTotalPendiente)));
            }
            return;
        }
        if (monto < MONTO_MINIMO) {
            throw new ErrorNegocio(
                    CodigoError.MONTO_NO_PERMITIDO,
                    "El monto mínimo es 10.000",
                    List.of(new CampoError("monto", "El monto mínimo es 10.000")));
        }
    }
}
