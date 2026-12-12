const FORMATO = new Intl.NumberFormat('es-CO', {
  maximumFractionDigits: 0,
  minimumFractionDigits: 0,
});

export function formatearPesos(valor: number): string {
  return FORMATO.format(valor);
}

export function parsearPesos(texto: string): number | null {
  const digitos = texto.replace(/[^\d]/g, '');
  if (!digitos) {
    return null;
  }
  const valor = Number(digitos);
  return Number.isSafeInteger(valor) ? valor : null;
}

export function aTextoMoneda(texto: string): string {
  const valor = parsearPesos(texto);
  return valor === null ? '' : formatearPesos(valor);
}

export function esEnteroPositivo(valor: number | null): valor is number {
  return valor !== null && Number.isInteger(valor) && valor > 0;
}
