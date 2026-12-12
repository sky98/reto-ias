export interface TarjetaSesion {
  readonly id: string;
  readonly numero: string;
  readonly franquicia: string;
  readonly estado: string;
}

export interface CuentaSesion {
  readonly numero: string;
}

export interface Pendiente {
  readonly interesMora: number;
  readonly cuotaManejo: number;
  readonly interesCorriente: number;
  readonly capitalFacturado: number;
  readonly capitalNoFacturado: number;
}

export interface TarjetaEstado {
  readonly id: string;
  readonly numero: string;
  readonly franquicia: string;
  readonly estado: string;
}

export interface EstadoTarjeta {
  readonly tarjeta: TarjetaEstado;
  readonly fechaCorte: string;
  readonly fechaLimitePago: string;
  readonly situacion: string;
  readonly pendiente: Pendiente;
  readonly pagoMinimoPendiente: number;
  readonly pagoTotalPendiente: number;
  readonly cupoDisponible: number;
}

export interface Imputacion {
  readonly interesMora: number;
  readonly cuotaManejo: number;
  readonly interesCorriente: number;
  readonly capitalFacturado: number;
  readonly capitalNoFacturado: number;
}

export interface PagoRegistrado {
  readonly id: string;
  readonly estado: string;
  readonly monto: number;
  readonly cuentaOrigen: string;
  readonly recibidoEn: string;
  readonly imputacion: Imputacion;
  readonly pagoMinimoPendiente: number;
  readonly pagoTotalPendiente: number;
  readonly situacion: string;
  readonly cupoDisponible: number;
}

export interface CampoError {
  readonly campo: string;
  readonly mensaje: string;
}

export interface ApiError {
  readonly codigo: string;
  readonly mensaje: string;
  readonly campos: readonly CampoError[];
  readonly detalle: Record<string, unknown>;
}
