import { Action, AttendanceState } from './models';

export const ACTION_LABEL: Record<Action, string> = {
  ENTRADA: 'Entrada', INICIO_PAUSA: 'Inicio de pausa', FIN_PAUSA: 'Fin de pausa', SALIDA: 'Salida',
};
export const STATE_LABEL: Record<AttendanceState, string> = {
  FUERA: 'Fuera de jornada', TRABAJANDO: 'Trabajando', PAUSA: 'En pausa',
};

/** 27930 s -> «7 h 45 min». Los segundos solo se muestran si se piden. */
export function duration(totalSeconds: number, withSeconds = false): string {
  const s = Math.max(0, Math.floor(totalSeconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = s % 60;
  const base = `${h} h ${String(m).padStart(2, '0')} min`;
  return withSeconds ? `${base} ${String(sec).padStart(2, '0')} s` : base;
}

/** Hora en la zona del CENTRO (no la del navegador) e indicando la zona (spec §6). */
export function timeIn(iso: string, tz: string, seconds = false): string {
  return new Intl.DateTimeFormat('es-ES', { timeZone: tz, hour: '2-digit', minute: '2-digit',
    second: seconds ? '2-digit' : undefined, hour12: false }).format(new Date(iso));
}
export function dateTimeIn(iso: string, tz: string): string {
  return new Intl.DateTimeFormat('es-ES', { timeZone: tz, day: '2-digit', month: '2-digit', year: 'numeric',
    hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(iso));
}
export function dayLabel(isoDate: string): string {
  const d = new Date(`${isoDate}T12:00:00`);
  return new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long' }).format(d);
}
export function isoDate(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}
export function euros(cents: number): string {
  return new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(cents / 100);
}
export const uuid = (): string => crypto.randomUUID();
