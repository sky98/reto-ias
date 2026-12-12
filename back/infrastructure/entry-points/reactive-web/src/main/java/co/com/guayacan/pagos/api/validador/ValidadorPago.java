package co.com.guayacan.pagos.api.validador;

import co.com.guayacan.pagos.api.dto.PagoRequest;
import co.com.guayacan.pagos.model.error.CampoError;
import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.usecase.registrarpago.ComandoRegistrarPago;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerRequest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class ValidadorPago {

    private static final Pattern CUENTA = Pattern.compile("\\d{11}");
    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    public String clienteId(ServerRequest request) {
        String clienteId = request.headers().firstHeader("X-Cliente-Id");
        if (clienteId == null || clienteId.isBlank()) {
            throw new ErrorNegocio(
                    CodigoError.CLIENTE_NO_AUTENTICADO,
                    "Falta el encabezado X-Cliente-Id");
        }
        return clienteId.trim();
    }

    public ComandoRegistrarPago comando(
            String tarjetaId, String clienteId, PagoRequest body, String idempotencyKey) {
        List<CampoError> campos = new ArrayList<>();

        String cuenta = body == null ? null : body.cuentaOrigen();
        if (cuenta == null || cuenta.isBlank()) {
            campos.add(new CampoError("cuentaOrigen", "La cuenta de origen es obligatoria"));
        } else if (!CUENTA.matcher(cuenta).matches()) {
            campos.add(new CampoError("cuentaOrigen", "La cuenta debe tener 11 dígitos"));
        }

        BigDecimal monto = body == null ? null : body.monto();
        long montoLargo = 0L;
        if (monto == null) {
            campos.add(new CampoError("monto", "El monto es obligatorio"));
        } else if (monto.signum() <= 0) {
            campos.add(new CampoError("monto", "El monto debe ser mayor a cero"));
        } else if (monto.scale() > 0) {
            campos.add(new CampoError("monto", "El monto debe ser un entero en pesos"));
        } else {
            montoLargo = monto.longValueExact();
        }

        String clave = idempotencyKey;
        if (clave != null) {
            clave = clave.trim();
            if (!IDEMPOTENCY_KEY.matcher(clave).matches()) {
                campos.add(new CampoError("Idempotency-Key",
                        "La clave debe tener entre 1 y 64 caracteres válidos"));
            }
        }

        if (!campos.isEmpty()) {
            throw new ErrorNegocio(CodigoError.DATOS_INVALIDOS, "La solicitud tiene datos inválidos", campos);
        }

        return new ComandoRegistrarPago(
                tarjetaId,
                clienteId,
                cuenta,
                montoLargo,
                clave);
    }
}
