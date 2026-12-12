import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { describe, beforeEach, afterEach, expect, it } from 'vitest';
import { EstadoTarjeta, PagoRegistrado } from './models';
import { PagoApiService, asApiError } from './pago-api.service';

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

const pago: PagoRegistrado = {
  id: 'PG-2026-0083001',
  estado: 'APLICADO',
  monto: 500_000,
  cuentaOrigen: 'XXXXXXX9908',
  recibidoEn: '2026-12-16T15:00:00Z',
  imputacion: {
    interesMora: 0,
    cuotaManejo: 0,
    interesCorriente: 0,
    capitalFacturado: 489_720,
    capitalNoFacturado: 10_280,
  },
  pagoMinimoPendiente: 0,
  pagoTotalPendiente: 3_409_720,
  situacion: 'AL_DIA',
  cupoDisponible: 4_590_280,
};

describe('PagoApiService', () => {
  let service: PagoApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(PagoApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('consulta el estado con X-Cliente-Id', () => {
    let respuesta: EstadoTarjeta | undefined;
    service.estado('TC-118204').subscribe((valor) => (respuesta = valor));

    const peticion = http.expectOne('/v1/tarjetas/TC-118204/estado');
    expect(peticion.request.method).toBe('GET');
    expect(peticion.request.headers.get('X-Cliente-Id')).toBe('P-3017');
    peticion.flush(estado);

    expect(respuesta).toEqual(estado);
  });

  it('paga con clave de idempotencia y cuerpo entero', () => {
    let respuesta: PagoRegistrado | undefined;
    service
      .pagar('TC-118204', { cuentaOrigen: '00451239908', monto: 500_000 }, 'clave-1')
      .subscribe((valor) => (respuesta = valor));

    const peticion = http.expectOne('/v1/tarjetas/TC-118204/pagos');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.headers.get('X-Cliente-Id')).toBe('P-3017');
    expect(peticion.request.headers.get('Idempotency-Key')).toBe('clave-1');
    expect(peticion.request.body).toEqual({
      cuentaOrigen: '00451239908',
      monto: 500_000,
    });
    peticion.flush(pago);

    expect(respuesta).toEqual(pago);
  });

  it('reconoce el cuerpo de error del contrato', () => {
    const error = asApiError({
      error: {
        codigo: 'PAGO_EXCEDE_DEUDA',
        mensaje: 'El monto supera el pago total pendiente',
        campos: [{ campo: 'monto', mensaje: 'No puede superar' }],
        detalle: { pagoTotalPendiente: 3_909_720 },
      },
    });

    expect(error?.codigo).toBe('PAGO_EXCEDE_DEUDA');
    expect(error?.campos[0].campo).toBe('monto');
    expect(error?.detalle['pagoTotalPendiente']).toBe(3_909_720);
  });
});
