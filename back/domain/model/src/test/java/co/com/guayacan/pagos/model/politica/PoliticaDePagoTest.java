package co.com.guayacan.pagos.model.politica;

import co.com.guayacan.pagos.model.error.CodigoError;
import co.com.guayacan.pagos.model.error.ErrorNegocio;
import co.com.guayacan.pagos.model.pago.Canal;
import co.com.guayacan.pagos.model.pago.EstadoPago;
import co.com.guayacan.pagos.model.pago.Pago;
import co.com.guayacan.pagos.model.tarjeta.EstadoTarjeta;
import co.com.guayacan.pagos.model.tarjeta.Imputacion;
import co.com.guayacan.pagos.model.tarjeta.Pendiente;
import co.com.guayacan.pagos.model.tarjeta.Situacion;
import co.com.guayacan.pagos.model.tarjeta.Tarjeta;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PoliticaDePagoTest {

    private static final Instant CORTE_FIN = Instant.parse("2026-12-01T05:00:00Z");

    private final Tarjeta tarjeta = new Tarjeta(
            "TC-118204", "P-3017", "8821", "VISA", EstadoTarjeta.ACTIVA,
            8_000_000, 12_480, 54_900, 182_340, 610_000, 3_420_000,
            LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 15));

    private Pago pago(String id, long monto, EstadoPago estado, String recibidoEn) {
        return new Pago(id, tarjeta.id(), "9908", "hash", monto, estado, Canal.WEB,
                Instant.parse(recibidoEn), Instant.parse(recibidoEn), null, null, null, null);
    }

    private final List<Pago> pagosDelEnunciado = List.of(
            pago("PG-0081150", 300_000, EstadoPago.APLICADO, "2026-12-01T03:20:00Z"),
            pago("PG-0081377", 400_000, EstadoPago.REVERSADO, "2026-12-05T14:05:00Z"),
            pago("PG-0081902", 250_000, EstadoPago.APLICADO, "2026-12-10T16:30:00Z"),
            pago("PG-0082655", 120_000, EstadoPago.APLICADO, "2026-12-16T02:40:00Z"));

    @Test
    void elPagoDelDiaDeCorteNoSeImputa() {
        Pendiente pendiente = PoliticaDePago.pendiente(tarjeta, pagosDelEnunciado);

        assertThat(pendiente.interesMora()).isZero();
        assertThat(pendiente.cuotaManejo()).isZero();
        assertThat(pendiente.interesCorriente()).isZero();
        assertThat(pendiente.capitalFacturado()).isEqualTo(489_720);
        assertThat(pendiente.capitalNoFacturado()).isEqualTo(3_420_000);
        assertThat(pendiente.pagoMinimo()).isEqualTo(489_720);
        assertThat(pendiente.pagoTotal()).isEqualTo(3_909_720);
    }

    @Test
    void elPagoReversadoNoSeImputa() {
        Pendiente conReversado = PoliticaDePago.pendiente(tarjeta, pagosDelEnunciado);
        Pendiente sinReversado = PoliticaDePago.pendiente(tarjeta, List.of(
                pagosDelEnunciado.get(0), pagosDelEnunciado.get(2), pagosDelEnunciado.get(3)));

        assertThat(conReversado).isEqualTo(sinReversado);
    }

    @Test
    void imputaEnElOrdenDelGlosario() {
        Pendiente pendiente = Pendiente.desde(tarjeta);
        Imputacion imputacion = PoliticaDePago.imputar(pendiente, 859_720);

        assertThat(imputacion.interesMora()).isEqualTo(12_480);
        assertThat(imputacion.cuotaManejo()).isEqualTo(54_900);
        assertThat(imputacion.interesCorriente()).isEqualTo(182_340);
        assertThat(imputacion.capitalFacturado()).isEqualTo(610_000);
        assertThat(imputacion.capitalNoFacturado()).isZero();
        assertThat(pendiente.menos(imputacion).pagoMinimo()).isZero();
    }

    @Test
    void elPagoExactamenteEnElFinDelCorteSiSeImputa() {
        Pago enElBorde = pago("PG-BORDE", 10_000, EstadoPago.APLICADO, "2026-12-01T05:00:00Z");

        Pendiente pendiente = PoliticaDePago.pendiente(tarjeta, List.of(enElBorde));

        assertThat(pendiente.interesMora()).isEqualTo(2_480);
    }

    @Test
    void finDelDiaDeCorteEnColombiaEsLasCincoUtc() {
        assertThat(PoliticaDePago.finDiaColombia(LocalDate.of(2026, 11, 30)))
                .isEqualTo(CORTE_FIN);
    }

    @Test
    void laMoraEmpiezaCuandoTerminaElDiaLimiteEnColombia() {
        assertThat(PoliticaDePago.situacion(
                Instant.parse("2026-12-16T04:59:59Z"), LocalDate.of(2026, 12, 15), 489_720))
                .isEqualTo(Situacion.AL_DIA);
        assertThat(PoliticaDePago.situacion(
                Instant.parse("2026-12-16T05:00:00Z"), LocalDate.of(2026, 12, 15), 489_720))
                .isEqualTo(Situacion.EN_MORA);
        assertThat(PoliticaDePago.situacion(
                Instant.parse("2026-12-16T05:00:00Z"), LocalDate.of(2026, 12, 15), 0))
                .isEqualTo(Situacion.AL_DIA);
    }

    @Test
    void cupoEsCeroEnMoraOFueraDeActiva() {
        Pendiente pendiente = new Pendiente(0, 0, 0, 489_720, 3_420_000);

        assertThat(PoliticaDePago.cupoDisponible(tarjeta, pendiente, Situacion.EN_MORA)).isZero();
        assertThat(PoliticaDePago.cupoDisponible(tarjeta, pendiente, Situacion.AL_DIA))
                .isEqualTo(4_090_280);

        Tarjeta bloqueada = new Tarjeta("TC-118377", "P-3017", "3391", "MASTERCARD",
                EstadoTarjeta.BLOQUEADA, 3_000_000, 0, 32_500, 41_870, 205_000, 640_000,
                LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 15));
        assertThat(PoliticaDePago.cupoDisponible(
                bloqueada, new Pendiente(0, 0, 0, 0, 640_000), Situacion.AL_DIA)).isZero();
    }

    @Test
    void validaMontoMinimoYSobrepago() {
        PoliticaDePago.validarMonto(10_000, 3_909_720);

        assertThatThrownBy(() -> PoliticaDePago.validarMonto(9_999, 3_909_720))
                .isInstanceOfSatisfying(ErrorNegocio.class,
                        error -> assertThat(error.getCodigo()).isEqualTo(CodigoError.MONTO_NO_PERMITIDO));

        assertThatThrownBy(() -> PoliticaDePago.validarMonto(3_909_721, 3_909_720))
                .isInstanceOfSatisfying(ErrorNegocio.class,
                        error -> assertThat(error.getCodigo()).isEqualTo(CodigoError.PAGO_EXCEDE_DEUDA));
    }

    @Test
    void siElTotalEsMenorADiezMilSoloSePuedePagarEseTotal() {
        PoliticaDePago.validarMonto(6_300, 6_300);

        assertThatThrownBy(() -> PoliticaDePago.validarMonto(5_000, 6_300))
                .isInstanceOfSatisfying(ErrorNegocio.class,
                        error -> assertThat(error.getCodigo()).isEqualTo(CodigoError.MONTO_NO_PERMITIDO));

        assertThatThrownBy(() -> PoliticaDePago.validarMonto(10_000, 6_300))
                .isInstanceOfSatisfying(ErrorNegocio.class,
                        error -> assertThat(error.getCodigo()).isEqualTo(CodigoError.PAGO_EXCEDE_DEUDA));
    }
}
