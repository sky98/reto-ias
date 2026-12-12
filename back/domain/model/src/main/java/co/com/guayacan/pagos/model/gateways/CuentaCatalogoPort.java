package co.com.guayacan.pagos.model.gateways;

public interface CuentaCatalogoPort {

    boolean pertenece(String clienteId, String cuenta);
}
