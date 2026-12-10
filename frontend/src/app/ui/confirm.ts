import { Injectable, signal } from '@angular/core';

export interface ConfirmOptions { title: string; message: string; confirmLabel?: string; danger?: boolean;
  /** Si se indica, hay que escribir un motivo (spec §6: cambios con efectos laborales piden motivo). */
  reason?: boolean; }
export interface ConfirmState extends ConfirmOptions { resolve: (v: { ok: boolean; reason: string }) => void; }

@Injectable({ providedIn: 'root' })
export class Confirm {
  readonly current = signal<ConfirmState | null>(null);

  ask(options: ConfirmOptions): Promise<{ ok: boolean; reason: string }> {
    return new Promise(resolve => this.current.set({ ...options, resolve }));
  }
}
