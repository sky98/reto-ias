package co.com.guayacan.pagos.api.dto;

import java.math.BigDecimal;

public record PagoRequest(BigDecimal monto, String cuentaOrigen) {
}
