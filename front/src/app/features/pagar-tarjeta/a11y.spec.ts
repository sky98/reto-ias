import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import * as axe from 'axe-core';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { App } from '../../app';
import { EstadoTarjeta } from '../../core/models';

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

describe('Accesibilidad de la pantalla', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('no presenta violaciones detectables por axe', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/v1/tarjetas/TC-118204/estado').flush(estado);
    fixture.detectChanges();

    const resultado = await axe.run(fixture.nativeElement, {
      rules: {
        // jsdom no calcula layout ni contraste real; el contraste se revisa
        // manualmente y en la revisión visual.
        'color-contrast': { enabled: false },
      },
    });

    expect(resultado.violations).toEqual([]);
  });
});
