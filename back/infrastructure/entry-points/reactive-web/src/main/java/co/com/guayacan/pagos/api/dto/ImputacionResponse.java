package co.com.guayacan.pagos.api.dto;

public record ImputacionResponse(
        long interesMora,
        long cuotaManejo,
        long interesCorriente,
        long capitalFacturado,
        long capitalNoFacturado) {
}
