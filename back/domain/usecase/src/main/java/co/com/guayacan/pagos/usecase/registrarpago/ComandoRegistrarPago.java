package co.com.guayacan.pagos.usecase.registrarpago;

public record ComandoRegistrarPago(
        String tarjetaId,
        String clienteId,
        String cuentaOrigen,
        long monto,
        String idempotencyKey) {
}
