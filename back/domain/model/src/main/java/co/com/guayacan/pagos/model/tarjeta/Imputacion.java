package co.com.guayacan.pagos.model.tarjeta;

public record Imputacion(
        long interesMora,
        long cuotaManejo,
        long interesCorriente,
        long capitalFacturado,
        long capitalNoFacturado) {

    public static Imputacion cero() {
        return new Imputacion(0, 0, 0, 0, 0);
    }

    public long total() {
        return interesMora + cuotaManejo + interesCorriente + capitalFacturado + capitalNoFacturado;
    }
}
