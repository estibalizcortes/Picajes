import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api';
import { isoDate } from '../../core/format';
import { HistoryView } from '../../core/models';
import { messageOf } from '../../core/toast';
import { PageHeader } from '../../ui/page-header';
import { State } from '../../ui/state';
import { HistoryDays } from '../../ui/history-days';

type Range = 'hoy' | 'semana' | 'mes' | 'otro';

@Component({
  selector: 'app-worker-history',
  imports: [FormsModule, State, PageHeader, HistoryDays],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Mi historial" subtitle="Tus fichajes originales, con la hora de cada centro." />
    <div class="card" style="margin-bottom:1rem">
      <div class="row" role="group" aria-label="Periodo">
        @for (r of ranges; track r.id) {
          <button type="button" class="btn small" [class.primary]="range() === r.id" (click)="pick(r.id)">{{ r.label }}</button>
        }
        <label class="small">Desde <input type="date" [ngModel]="from()" (ngModelChange)="custom($event, to())" style="width:auto"></label>
        <label class="small">Hasta <input type="date" [ngModel]="to()" (ngModelChange)="custom(from(), $event)" style="width:auto"></label>
      </div>
    </div>
    <app-state [loading]="loading()" [error]="error()" [empty]="!!view() && view()!.days.length === 0"
               emptyText="No hay fichajes en este periodo.">
      <app-history-days [view]="view()" />
    </app-state>`,
})
export class WorkerHistory {
  private readonly api = inject(Api);
  readonly ranges: { id: Range; label: string }[] = [
    { id: 'hoy', label: 'Hoy' }, { id: 'semana', label: 'Esta semana' }, { id: 'mes', label: 'Este mes' }];
  readonly range = signal<Range>('semana');
  readonly from = signal('');
  readonly to = signal('');
  readonly view = signal<HistoryView | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);

  constructor() { this.pick('semana'); }

  pick(r: Range): void {
    this.range.set(r);
    const today = new Date();
    const start = new Date(today);
    if (r === 'semana') start.setDate(today.getDate() - ((today.getDay() + 6) % 7));
    if (r === 'mes') start.setDate(1);
    this.from.set(isoDate(start));
    this.to.set(isoDate(today));
    void this.load();
  }

  custom(from: string, to: string): void {
    this.range.set('otro');
    this.from.set(from);
    this.to.set(to);
    if (from && to) void this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.view.set(await this.api.get<HistoryView>('/attendance/history', { from: this.from(), to: this.to() }));
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se ha podido cargar el historial.'));
    } finally {
      this.loading.set(false);
    }
  }
}
