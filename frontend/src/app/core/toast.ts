import { Injectable, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

export interface ToastMsg { id: number; kind: 'ok' | 'danger' | 'info'; text: string; }

/** Avisos efimeros. Los errores se traducen a un mensaje comprensible, nunca a codigos crudos. */
@Injectable({ providedIn: 'root' })
export class Toasts {
  readonly items = signal<ToastMsg[]>([]);
  private seq = 0;

  ok(text: string): void { this.push('ok', text); }
  info(text: string): void { this.push('info', text); }
  error(err: unknown, fallback = 'No se ha podido completar la accion.'): void {
    this.push('danger', messageOf(err, fallback), 8000);
  }

  private push(kind: ToastMsg['kind'], text: string, ms = 5000): void {
    const id = ++this.seq;
    this.items.update(l => [...l, { id, kind, text }]);
    setTimeout(() => this.dismiss(id), ms);
  }
  dismiss(id: number): void { this.items.update(l => l.filter(t => t.id !== id)); }
}

const FRIENDLY: Record<string, string> = {
  CUPO_EMPLEADOS: 'Tu plan no admite mas empleados activos. Ajusta el plan o da de baja a alguien.',
  CUPO_CENTROS: 'Tu plan no admite mas centros activos.',
  ALTAS_BLOQUEADAS: 'La suscripcion no permite altas nuevas en este momento.',
  FUNCION_NO_INCLUIDA: 'Esta funcion no esta incluida en tu plan.',
  FUNCION_BLOQUEADA: 'La suscripcion no permite cambios nuevos en esta funcion.',
  SERVICIO_CERRADO: 'El servicio esta cerrado. Solicita la exportacion de tus registros.',
  ESTADO_INVALIDO: 'Esa accion no es valida ahora mismo. Revisa tu estado actual.',
  CENTRO_NO_PERMITIDO: 'No estas adscrito a ese centro.',
  EMPLEO_NO_VIGENTE: 'No tienes un periodo de empleo vigente.',
  CODIGO_DUPLICADO: 'Ya existe un empleado con ese codigo.',
  EMPLEADO_EN_BAJA: 'Ese codigo pertenece a un empleado de baja: usa «Reincorporar».',
  JORNADA_ABIERTA: 'La persona tiene una jornada abierta. Cierrala antes de continuar.',
  ULTIMO_ADMIN: 'No se puede quitar al ultimo administrador de la empresa.',
  EMAIL_NO_DISPONIBLE: 'Ese correo no se puede usar para una cuenta nueva.',
  MFA_REQUERIDO: 'Este perfil exige verificacion en dos pasos.',
  SIN_PERMISO: 'No tienes permiso para hacer esto.',
  SIN_ACCESO: 'No tienes acceso a este recurso.',
  NO_ENCONTRADO: 'No se ha encontrado lo que buscas.',
  DEMASIADAS_PETICIONES: 'Demasiados intentos. Espera unos minutos.',
  IDP_NO_DISPONIBLE: 'El servicio de identidad no esta disponible ahora. Reintenta en un momento.',
};

export function messageOf(err: unknown, fallback = 'No se ha podido completar la accion.'): string {
  if (err instanceof HttpErrorResponse) {
    if (err.status === 0) return 'Sin conexion con el servidor. No se ha registrado nada.';
    const body = err.error as { code?: string; message?: string } | null;
    if (body?.code && FRIENDLY[body.code]) return FRIENDLY[body.code];
    if (body?.message) return body.message;
    if (err.status === 429) return FRIENDLY['DEMASIADAS_PETICIONES'];
  }
  return fallback;
}

export function codeOf(err: unknown): string | null {
  return err instanceof HttpErrorResponse ? ((err.error as { code?: string } | null)?.code ?? null) : null;
}
