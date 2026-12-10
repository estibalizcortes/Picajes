import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

@Component({
  selector: 'app-pager',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav class="row between" aria-label="Paginacion">
      <span class="muted small" aria-live="polite">{{ from() }}–{{ to() }} de {{ total() }}</span>
      <span class="row">
        <button type="button" class="btn small" [disabled]="page() === 0" (click)="go.emit(page() - 1)">Anterior</button>
        <button type="button" class="btn small" [disabled]="(page() + 1) * size() >= total()" (click)="go.emit(page() + 1)">Siguiente</button>
      </span>
    </nav>`,
})
export class Pager {
  readonly page = input.required<number>();
  readonly size = input.required<number>();
  readonly total = input.required<number>();
  readonly go = output<number>();
  readonly from = computed(() => (this.total() === 0 ? 0 : this.page() * this.size() + 1));
  readonly to = computed(() => Math.min((this.page() + 1) * this.size(), this.total()));
}
