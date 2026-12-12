import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { finalize } from 'rxjs';
import { aTextoMoneda, formatearPesos, parsearPesos } from '../../core/moneda';
import { ApiError, EstadoTarjeta, PagoRegistrado } from '../../core/models';
import { PagoApiService, asApiError } from '../../core/pago-api.service';
import {
  CUENTAS,
  TARJETAS,
  enmascararCuenta,
  etiquetaEstado,
} from '../../core/sesion.mock';

@Component({
  selector: 'app-pagar-tarjeta',
  imports: [ReactiveFormsModule],
  templateUrl: './pagar-tarjeta.page.html',
  styleUrl: './pagar-tarjeta.page.css',
})
export class PagarTarjetaPage {
  private readonly api = inject(PagoApiService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly resumenRef = viewChild<ElementRef<HTMLElement>>('resumenRef');

  readonly tarjetas = TARJETAS;
  readonly cuentas = CUENTAS;
  readonly formatearPesos = formatearPesos;
  readonly enmascararCuenta = enmascararCuenta;
  readonly etiquetaEstado = etiquetaEstado;

  readonly tarjetaId = new FormControl(TARJETAS[0].id, { nonNullable: true });
  readonly cuenta = new FormControl(CUENTAS[0].numero, { nonNullable: true });
  readonly montoTexto = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required],
  });

  /**
   * FormGroup obligatorio para que Angular intercepte el submit y evite el
   * GET nativo del navegador. Sin él, el formulario recargaba la página.
   */
  readonly form = new FormGroup({
    cuenta: this.cuenta,
    montoTexto: this.montoTexto,
  });

  readonly estado = signal<EstadoTarjeta | null>(null);
  readonly resultado = signal<PagoRegistrado | null>(null);
  readonly cargando = signal(false);
  readonly enviando = signal(false);
  readonly errorGeneral = signal<string | null>(null);
  readonly errorMonto = signal<string | null>(null);
  readonly claveIdempotencia = signal<string | null>(null);
  readonly montoActual = signal<number | null>(null);

  readonly resumen = computed(() => this.errorGeneral() ?? this.errorMonto());

  readonly montoValido = computed(() => {
    const estado = this.estado();
    const monto = this.montoActual();
    if (!estado || monto === null || monto <= 0) {
      return false;
    }
    if (monto > estado.pagoTotalPendiente) {
      return false;
    }
    if (estado.pagoTotalPendiente < 10_000) {
      return monto === estado.pagoTotalPendiente;
    }
    return monto >= 10_000;
  });

  constructor() {
    this.cargarEstado();

    this.tarjetaId.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.cambiarTarjeta());

    this.cuenta.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.reiniciarIntento());

    this.montoTexto.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((texto) => {
        this.montoActual.set(parsearPesos(texto));
        this.errorMonto.set(null);
        this.claveIdempotencia.set(null);
        this.resultado.set(null);
      });

    effect(() => {
      if (this.resumen()) {
        setTimeout(() => this.resumenRef()?.nativeElement.focus(), 0);
      }
    });
  }

  cargarEstado(): void {
    this.cargando.set(true);
    this.errorGeneral.set(null);
    this.api
      .estado(this.tarjetaId.value)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.cargando.set(false)),
      )
      .subscribe({
        next: (estado) => this.estado.set(estado),
        error: () =>
          this.errorGeneral.set(
            'No fue posible consultar la tarjeta. Revisa la conexión e inténtalo de nuevo.',
          ),
      });
  }

  cambiarTarjeta(): void {
    this.estado.set(null);
    this.reiniciarIntento();
    this.montoTexto.setValue('', { emitEvent: false });
    this.montoActual.set(null);
    this.cargarEstado();
  }

  escribirMonto(event: Event): void {
    const input = event.target as HTMLInputElement;
    const texto = aTextoMoneda(input.value);
    input.value = texto;
    this.montoTexto.setValue(texto);
  }

  usarMinimo(): void {
    const estado = this.estado();
    if (estado) {
      this.montoTexto.setValue(formatearPesos(estado.pagoMinimoPendiente));
    }
  }

  usarTotal(): void {
    const estado = this.estado();
    if (estado) {
      this.montoTexto.setValue(formatearPesos(estado.pagoTotalPendiente));
    }
  }

  pagar(): void {
    const estado = this.estado();
    if (!estado || this.enviando()) {
      return;
    }

    const monto = parsearPesos(this.montoTexto.value);
    const errorValidacion = this.validarMonto(monto, estado);
    if (errorValidacion) {
      this.errorMonto.set(errorValidacion);
      this.montoTexto.markAsTouched();
      return;
    }

    const clave = this.claveIdempotencia() ?? crypto.randomUUID();
    this.claveIdempotencia.set(clave);
    this.enviando.set(true);
    this.errorGeneral.set(null);
    this.errorMonto.set(null);

    this.api
      .pagar(
        this.tarjetaId.value,
        { cuentaOrigen: this.cuenta.value, monto: monto as number },
        clave,
      )
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.enviando.set(false)),
      )
      .subscribe({
        next: (pago) => {
          this.resultado.set(pago);
          this.claveIdempotencia.set(null);
          this.montoTexto.setValue('', { emitEvent: false });
          this.montoActual.set(null);
          this.cargarEstado();
        },
        error: (error: unknown) => this.manejarError(error),
      });
  }

  private validarMonto(
    monto: number | null,
    estado: EstadoTarjeta,
  ): string | null {
    if (monto === null || monto <= 0) {
      return 'Ingresa un monto en pesos.';
    }
    if (monto > estado.pagoTotalPendiente) {
      return `El monto no puede superar el pago total pendiente (${formatearPesos(
        estado.pagoTotalPendiente,
      )}).`;
    }
    if (
      estado.pagoTotalPendiente < 10_000 &&
      monto !== estado.pagoTotalPendiente
    ) {
      return `Debes pagar exactamente ${formatearPesos(
        estado.pagoTotalPendiente,
      )}.`;
    }
    if (estado.pagoTotalPendiente >= 10_000 && monto < 10_000) {
      return 'El monto mínimo es 10.000.';
    }
    return null;
  }

  private manejarError(error: unknown): void {
    const apiError: ApiError | null = asApiError(error);
    if (apiError) {
      const campoMonto = apiError.campos.find((campo) => campo.campo === 'monto');
      if (campoMonto) {
        this.errorMonto.set(campoMonto.mensaje);
        return;
      }
      this.errorGeneral.set(apiError.mensaje);
      return;
    }

    if (
      error instanceof HttpErrorResponse &&
      (error.status === 0 || error.status >= 500)
    ) {
      this.errorGeneral.set(
        'No sabemos si el pago se aplicó. Actualiza el estado antes de reintentar.',
      );
      return;
    }

    this.errorGeneral.set(
      'No fue posible procesar el pago. Actualiza el estado e inténtalo de nuevo.',
    );
  }

  private reiniciarIntento(): void {
    this.resultado.set(null);
    this.errorGeneral.set(null);
    this.errorMonto.set(null);
    this.claveIdempotencia.set(null);
  }
}
