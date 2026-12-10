import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** Estados de carga, error, vacio y sin permiso uniformes en todos los listados (spec §6). */
@Component({
  selector: 'app-state',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (loading()) {
      <div class="card center muted" role="status" aria-live="polite">Cargando…</div>
    } @else if (error()) {
      <div class="alert danger" role="alert">{{ error() }}</div>
    } @else if (empty()) {
      <div class="card center muted">{{ emptyText() }}</div>
    } @else {
      <ng-content />
    }`,
})
export class State {
  readonly loading = input(false);
  readonly error = input<string | null>(null);
  readonly empty = input(false);
  readonly emptyText = input('No hay nada que mostrar.');
}
