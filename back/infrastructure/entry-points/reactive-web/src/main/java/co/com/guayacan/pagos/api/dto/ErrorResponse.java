package co.com.guayacan.pagos.api.dto;

import java.util.List;
import java.util.Map;

public record ErrorResponse(
        String codigo,
        String mensaje,
        List<CampoErrorResponse> campos,
        Map<String, Object> detalle) {
}
