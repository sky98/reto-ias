import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { EstadoTarjeta, PagoRegistrado } from '../../core/models';
import { PagarTarjetaPage } from './pagar-tarjeta.page';

const estado: EstadoTarjeta = {
  tarjeta: {
    id: 'TC-118204',
    numero: 'XXXXXXXXXXXX8821',
    franquicia: 'VISA',
    estado: 'ACTIVA',
  },
  fechaCorte: '2026-11-30',
  fechaLimitePago: '2026-12-15',
  situacion: 'EN_MORA',
  pendiente: {
    interesMora: 0,
    cuotaManejo: 0,
    interesCorriente: 0,
    capitalFacturado: 489_720,
    capitalNoFacturado: 3_420_000,
  },
  pagoMinimoPendiente: 489_720,
  pagoTotalPendiente: 3_909_720,
  cupoDisponible: 0,
};

const estadoAlDia: EstadoTarjeta = {
  ...estado,
  situacion: 'AL_DIA',
  pendiente: {
    ...estado.pendiente,
    capitalFacturado: 0,
    capitalNoFacturado: 3_420_000,
  },
  pagoMinimoPendiente: 0,
  pagoTotalPendiente: 3_420_000,
  cupoDisponible: 4_580_000,
};

const pago: PagoRegistrado = {
  id: 'PG-2026-0083001',
  estado: 'APLICADO',
  monto: 489_720,
  cuentaOrigen: 'XXXXXXX9908',
  recibidoEn: '2026-12-16T15:00:00Z',
  imputacion: {
    interesMora: 0,
    cuotaManejo: 0,
    interesCorriente: 0,
    capitalFacturado: 489_720,
    capitalNoFacturado: 0,
  },
  pagoMinimoPendiente: 0,
  pagoTotalPendiente: 3_420_000,
  situacion: 'AL_DIA',
  cupoDisponible: 4_580_000,
};

describe('PagarTarjetaPage', () => {
  let fixture: ComponentFixture<PagarTarjetaPage>;
  let http: HttpTestingController;

  const urlEstado = '/v1/tarjetas/TC-118204/estado';
  const urlPago = '/v1/tarjetas/TC-118204/pagos';

  function crear(estadoInicial: EstadoTarjeta = estado): void {
    fixture = TestBed.createComponent(PagarTarjetaPage);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(urlEstado).flush(estadoInicial);
    fixture.detectChanges();
  }

  beforeEach(() => {
    vi.stubGlobal('crypto', { randomUUID: () => 'clave-fija' } as unknown as Crypto);
    TestBed.configureTestingModule({
      imports: [PagarTarjetaPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
  });

  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
  });

  it('muestra tarjeta, situación, mínimo y total', () => {
    crear();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('XXXXXXXXXXXX8821');
    expect(texto).toContain('En mora');
    expect(texto).toContain('489.720');
    expect(texto).toContain('3.909.720');
    expect(texto).toContain('2026-12-15');
  });

  it('al cambiar de tarjeta consulta el nuevo estado', () => {
    crear();

    fixture.componentInstance.tarjetaId.setValue('TC-118377');
    http.expectOne('/v1/tarjetas/TC-118377/estado').flush({
      ...estado,
      tarjeta: { ...estado.tarjeta, id: 'TC-118377', numero: 'XXXXXXXXXXXX3391', estado: 'BLOQUEADA' },
      situacion: 'AL_DIA',
      pagoMinimoPendiente: 0,
      pagoTotalPendiente: 640_000,
      cupoDisponible: 0,
    });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('BLOQUEADA');
  });

  it('el botón de pago mínimo usa el formato colombiano', () => {
    crear();

    fixture.componentInstance.usarMinimo();
    fixture.detectChanges();

    expect(fixture.componentInstance.montoTexto.value).toBe('489.720');
  });

  it('deshabilita Pagar si no hay un monto válido', () => {
    crear();
    const botonPagar = () =>
      fixture.nativeElement.querySelector(
        'form button[type="submit"]',
      ) as HTMLButtonElement;

    expect(botonPagar().disabled).toBe(true);

    fixture.componentInstance.usarMinimo();
    fixture.detectChanges();
    expect(botonPagar().disabled).toBe(false);

    fixture.componentInstance.montoTexto.setValue('9.999');
    fixture.detectChanges();
    expect(botonPagar().disabled).toBe(true);

    fixture.componentInstance.montoTexto.setValue('500.000');
    fixture.detectChanges();
    expect(botonPagar().disabled).toBe(false);
  });

  it('no envía un pago menor a 10.000', () => {
    crear();
    fixture.componentInstance.montoTexto.setValue('9.999');

    fixture.componentInstance.pagar();

    expect(fixture.componentInstance.errorMonto()).toContain('10.000');
    http.expectNone(urlPago);
  });

  it('envía el pago, muestra la imputación y refresca el estado', () => {
    crear();
    fixture.componentInstance.usarMinimo();

    fixture.componentInstance.pagar();

    const peticion = http.expectOne(urlPago);
    expect(peticion.request.headers.get('Idempotency-Key')).toBe('clave-fija');
    expect(peticion.request.body).toEqual({
      cuentaOrigen: '00451239908',
      monto: 489_720,
    });
    peticion.flush(pago);
    http.expectOne(urlEstado).flush(estadoAlDia);
    fixture.detectChanges();

    const texto = fixture.nativeElement.textContent as string;
    expect(texto).toContain('Pago aplicado');
    expect(texto).toContain('PG-2026-0083001');
    expect(texto).toContain('Imputación del pago');
    expect(texto).toContain('Al día');
  });

  it('el submit del formulario envía el pago y no recarga la página', () => {
    crear();
    fixture.componentInstance.usarMinimo();
    fixture.detectChanges();

    const boton = fixture.nativeElement.querySelector(
      'form button[type="submit"]',
    ) as HTMLButtonElement;
    boton.click();

    const peticion = http.expectOne(urlPago);
    expect(peticion.request.method).toBe('POST');
    peticion.flush(pago);
    http.expectOne(urlEstado).flush(estadoAlDia);
  });

  it('mapea el error de monto del servidor junto al campo', () => {
    crear();
    fixture.componentInstance.usarTotal();

    fixture.componentInstance.pagar();

    const peticion = http.expectOne(urlPago);
    peticion.flush(
      {
        codigo: 'MONTO_NO_PERMITIDO',
        mensaje: 'El monto no cumple las reglas del pago',
        campos: [{ campo: 'monto', mensaje: 'El monto mínimo es 10.000' }],
        detalle: {},
      },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    fixture.detectChanges();

    expect(fixture.componentInstance.errorMonto()).toBe('El monto mínimo es 10.000');
    expect(fixture.nativeElement.textContent).toContain('El monto mínimo es 10.000');
  });

  it('reutiliza la clave de idempotencia al reintentar tras un 504', () => {
    crear();
    fixture.componentInstance.usarMinimo();

    fixture.componentInstance.pagar();
    http
      .expectOne(urlPago)
      .flush('', { status: 504, statusText: 'Gateway Timeout' });

    expect(fixture.componentInstance.claveIdempotencia()).toBe('clave-fija');
    expect(fixture.componentInstance.errorGeneral()).toContain('No sabemos si el pago se aplicó');

    fixture.componentInstance.pagar();
    const reintento = http.expectOne(urlPago);
    expect(reintento.request.headers.get('Idempotency-Key')).toBe('clave-fija');
    reintento.flush(pago);
    http.expectOne(urlEstado).flush(estadoAlDia);
  });
});
