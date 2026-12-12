package co.com.guayacan.pagos.api.dto;

public record PendienteResponse(
        long interesMora,
        long cuotaManejo,
        long interesCorriente,
        long capitalFacturado,
        long capitalNoFacturado) {
}
