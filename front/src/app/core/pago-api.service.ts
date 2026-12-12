import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ApiError,
  EstadoTarjeta,
  PagoRegistrado,
} from './models';
import { CLIENTE_ID } from './sesion.mock';

export interface PagoBody {
  readonly cuentaOrigen: string;
  readonly monto: number;
}

@Injectable({ providedIn: 'root' })
export class PagoApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/v1';

  estado(tarjetaId: string): Observable<EstadoTarjeta> {
    return this.http.get<EstadoTarjeta>(
      `${this.baseUrl}/tarjetas/${encodeURIComponent(tarjetaId)}/estado`,
      { headers: this.cabeceras() },
    );
  }

  pagar(
    tarjetaId: string,
    body: PagoBody,
    idempotencyKey: string | null,
  ): Observable<PagoRegistrado> {
    let headers = this.cabeceras();
    if (idempotencyKey) {
      headers = headers.set('Idempotency-Key', idempotencyKey);
    }
    return this.http.post<PagoRegistrado>(
      `${this.baseUrl}/tarjetas/${encodeURIComponent(tarjetaId)}/pagos`,
      body,
      { headers },
    );
  }

  private cabeceras(): HttpHeaders {
    return new HttpHeaders({ 'X-Cliente-Id': CLIENTE_ID });
  }
}

export function asApiError(error: unknown): ApiError | null {
  if (typeof error !== 'object' || error === null || !('error' in error)) {
    return null;
  }
  const body = (error as { error: unknown }).error;
  if (typeof body !== 'object' || body === null) {
    return null;
  }
  const posible = body as Partial<ApiError>;
  if (typeof posible.codigo !== 'string' || typeof posible.mensaje !== 'string') {
    return null;
  }
  return {
    codigo: posible.codigo,
    mensaje: posible.mensaje,
    campos: Array.isArray(posible.campos) ? posible.campos : [],
    detalle:
      typeof posible.detalle === 'object' && posible.detalle !== null
        ? posible.detalle
        : {},
  };
}
