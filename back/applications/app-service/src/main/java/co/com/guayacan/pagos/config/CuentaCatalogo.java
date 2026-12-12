package co.com.guayacan.pagos.config;

import co.com.guayacan.pagos.model.gateways.CuentaCatalogoPort;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class CuentaCatalogo implements CuentaCatalogoPort {

    private static final Map<String, Set<String>> CUENTAS = Map.of(
            "P-3017", Set.of("00451239908", "00451239917"),
            "P-4450", Set.of("00460077120"),
            "P-5562", Set.of("00470031288"));

    @Override
    public boolean pertenece(String clienteId, String cuenta) {
        return CUENTAS.getOrDefault(clienteId, Set.of()).contains(cuenta);
    }
}
