import { ChangeDetectionStrategy, Component, ElementRef, effect, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Toasts } from '../core/toast';
import { Confirm } from './confirm';

/** Avisos y cuadro de confirmacion con <dialog> nativo (foco atrapado y Esc de serie). */
@Component({
  selector: 'app-overlays',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: [`
    .toasts { position: fixed; right: 1rem; bottom: calc(var(--tab-h) + 1rem); display: flex; flex-direction: column;
      gap: .5rem; z-index: 90; max-width: min(92vw, 420px); }
    @media (min-width: 900px) { .toasts { bottom: 1rem; } }
  `],
  template: `
    <div class="toasts" aria-live="polite">
      @for (t of toasts.items(); track t.id) {
        <div class="alert" [class.ok]="t.kind === 'ok'" [class.danger]="t.kind === 'danger'" [class.info]="t.kind === 'info'"
             [attr.role]="t.kind === 'danger' ? 'alert' : 'status'">
          <span>{{ t.text }}</span>
          <button type="button" class="btn small ghost" (click)="toasts.dismiss(t.id)" aria-label="Cerrar aviso">×</button>
        </div>
      }
    </div>
    <dialog #dlg (cancel)="close(false)">
      @if (confirm.current(); as c) {
        <h2>{{ c.title }}</h2>
        <p>{{ c.message }}</p>
        @if (c.reason) {
          <div class="field">
            <label for="confirm-reason">Motivo (obligatorio)</label>
            <textarea id="confirm-reason" [(ngModel)]="reason" rows="3" maxlength="300"></textarea>
          </div>
        }
        <div class="row" style="justify-content:flex-end">
          <button type="button" class="btn" (click)="close(false)">Cancelar</button>
          <button type="button" class="btn" [class.danger]="c.danger" [class.primary]="!c.danger"
                  [disabled]="c.reason && reason().trim().length < 3" (click)="close(true)">{{ c.confirmLabel ?? 'Confirmar' }}</button>
        </div>
      }
    </dialog>`,
})
export class Overlays {
  readonly toasts = inject(Toasts);
  readonly confirm = inject(Confirm);
  readonly reason = signal('');
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');

  constructor() {
    effect(() => {
      const el = this.dlg().nativeElement;
      if (this.confirm.current()) {
        this.reason.set('');
        if (!el.open) el.showModal();
      } else if (el.open) {
        el.close();
      }
    });
  }

  close(ok: boolean): void {
    const c = this.confirm.current();
    if (!c) return;
    this.confirm.current.set(null);
    c.resolve({ ok, reason: this.reason().trim() });
  }
}
