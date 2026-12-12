package co.com.guayacan.pagos.r2dbc.adapter;

import co.com.guayacan.pagos.model.gateways.TarjetaRepository;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import co.com.guayacan.pagos.r2dbc.mapper.R2dbcMappers;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class TarjetaR2dbcAdapter implements TarjetaRepository {

    private static final String SELECT = """
            SELECT id, cliente_id, numero_ultimos4, franquicia, estado, cupo_total,
                   interes_mora, cuota_manejo, interes_corriente, capital_facturado,
                   capital_no_facturado, fecha_corte, fecha_limite_pago
            FROM tarjeta
            WHERE id = :id AND cliente_id = :clienteId
            """;

    private final DatabaseClient databaseClient;

    public TarjetaR2dbcAdapter(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    @Override
    public Mono<Tarjeta> buscarPorIdYCliente(String tarjetaId, String clienteId) {
        return databaseClient.sql(SELECT)
                .bind("id", tarjetaId)
                .bind("clienteId", clienteId)
                .map((row, metadata) -> R2dbcMappers.tarjeta(row))
                .one();
    }
}
