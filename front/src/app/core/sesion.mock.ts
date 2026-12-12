import { CuentaSesion, TarjetaSesion } from './models';

export const CLIENTE_ID = 'P-3017';

/**
 * Sesión simulada del enunciado. Los números completos viven solo en memoria
 * para construir la petición; en pantalla se muestran enmascarados.
 */
export const TARJETAS: readonly TarjetaSesion[] = [
  { id: 'TC-118204', numero: 'XXXXXXXXXXXX8821', franquicia: 'VISA', estado: 'ACTIVA' },
  { id: 'TC-118377', numero: 'XXXXXXXXXXXX3391', franquicia: 'MASTERCARD', estado: 'BLOQUEADA' },
  { id: 'TC-118590', numero: 'XXXXXXXXXXXX0640', franquicia: 'VISA', estado: 'CANCELADA' },
];

export const CUENTAS: readonly CuentaSesion[] = [
  { numero: '00451239908' },
  { numero: '00451239917' },
];

export function enmascararCuenta(numero: string): string {
  return 'XXXXXXX' + numero.slice(-4);
}

export function enmascararTarjeta(numero: string): string {
  return 'XXXXXXXXXXXX' + numero.slice(-4);
}

export function etiquetaEstado(estado: string): string {
  return estado.replace('_', ' ');
}
