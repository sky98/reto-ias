package co.com.guayacan.pagos.model.tarjeta;

/**
 * Pendiente por concepto. Siempre se calcula desde los valores al corte menos
 * los pagos APLICADO recibidos después del corte, en orden de recepción.
 */
public record Pendiente(
        long interesMora,
        long cuotaManejo,
        long interesCorriente,
        long capitalFacturado,
        long capitalNoFacturado) {

    public static Pendiente desde(Tarjeta tarjeta) {
        return new Pendiente(
                tarjeta.interesMora(),
                tarjeta.cuotaManejo(),
                tarjeta.interesCorriente(),
                tarjeta.capitalFacturado(),
                tarjeta.capitalNoFacturado());
    }

    public long pagoMinimo() {
        return interesMora + cuotaManejo + interesCorriente + capitalFacturado;
    }

    public long pagoTotal() {
        return pagoMinimo() + capitalNoFacturado;
    }

    public long capitalPendiente() {
        return capitalFacturado + capitalNoFacturado;
    }

    public Pendiente menos(Imputacion imputacion) {
        return new Pendiente(
                interesMora - imputacion.interesMora(),
                cuotaManejo - imputacion.cuotaManejo(),
                interesCorriente - imputacion.interesCorriente(),
                capitalFacturado - imputacion.capitalFacturado(),
                capitalNoFacturado - imputacion.capitalNoFacturado());
    }
}
