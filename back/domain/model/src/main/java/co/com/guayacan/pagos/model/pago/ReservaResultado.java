package co.com.guayacan.pagos.model.pago;

import co.com.guayacan.pagos.model.error.CodigoError;

public sealed interface ReservaResultado {

    record Reservado(Pago pago) implements ReservaResultado {
    }

    record Replay(Pago pago) implements ReservaResultado {
    }

    record EnProceso(Pago pago) implements ReservaResultado {
    }

    record Conflicto(Pago pago) implements ReservaResultado {
    }

    record Rechazado(CodigoError codigo, long pagoTotalPendiente) implements ReservaResultado {
    }
}
