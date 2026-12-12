package co.com.guayacan.pagos.model.error;

import java.util.List;
import java.util.Map;

/**
 * Error de negocio. No conoce HTTP: solo un código, un mensaje, campos con
 * error y detalle adicional. El entry point decide el status.
 */
public class ErrorNegocio extends RuntimeException {

    private final CodigoError codigo;
    private final List<CampoError> campos;
    private final Map<String, Object> detalle;

    public ErrorNegocio(CodigoError codigo, String mensaje) {
        this(codigo, mensaje, List.of(), Map.of());
    }

    public ErrorNegocio(CodigoError codigo, String mensaje, List<CampoError> campos) {
        this(codigo, mensaje, campos, Map.of());
    }

    public ErrorNegocio(CodigoError codigo, String mensaje, List<CampoError> campos, Map<String, Object> detalle) {
        super(mensaje);
        this.codigo = codigo;
        this.campos = List.copyOf(campos);
        this.detalle = Map.copyOf(detalle);
    }

    public CodigoError getCodigo() {
        return codigo;
    }

    public List<CampoError> getCampos() {
        return campos;
    }

    public Map<String, Object> getDetalle() {
        return detalle;
    }
}
