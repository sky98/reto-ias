import { describe, expect, it } from 'vitest';
import { aTextoMoneda, formatearPesos, parsearPesos } from './moneda';

describe('moneda', () => {
  it('formatea pesos con punto de miles', () => {
    expect(formatearPesos(1_250_000)).toBe('1.250.000');
    expect(formatearPesos(6_300)).toBe('6.300');
  });

  it('parsea el formato colombiano a entero', () => {
    expect(parsearPesos('1.250.000')).toBe(1_250_000);
    expect(parsearPesos('1250000')).toBe(1_250_000);
    expect(parsearPesos('$ 1.250.000')).toBe(1_250_000);
    expect(parsearPesos('')).toBeNull();
    expect(parsearPesos('abc')).toBeNull();
  });

  it('normaliza mientras se escribe', () => {
    expect(aTextoMoneda('1250000')).toBe('1.250.000');
    expect(aTextoMoneda('1.250.000')).toBe('1.250.000');
    expect(aTextoMoneda('')).toBe('');
  });
});
