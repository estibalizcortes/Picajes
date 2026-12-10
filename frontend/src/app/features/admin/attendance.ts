import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api';
import { ACTION_LABEL, dateTimeIn, isoDate } from '../../core/format';
import { Center, EventView, HistoryView, Page } from '../../core/models';
import { messageOf } from '../../core/toast';
import { HistoryDays } from '../../ui/history-days';
import { PageHeader } from '../../ui/page-header';
import { Pager } from '../../ui/pager';
import { State } from '../../ui/state';

@Component({
  selector: 'app-attendance',
  imports: [FormsModule, State, PageHeader, Pager, HistoryDays],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Fichajes" subtitle="Registros ORIGINALES de las personas de tu ámbito. Nada aquí se puede editar." />
    <form class="card row" style="margin-bottom:1rem" (ngSubmit)="search()">
      <div class="field" style="margin:0"><label for="f">Desde</label><input id="f" name="f" type="date" [(ngModel)]="from"></div>
      <div class="field" style="margin:0"><label for="t">Hasta</label><input id="t" name="t" type="date" [(ngModel)]="to"></div>
      <div class="field" style="margin:0;min-width:180px"><label for="c">Centro</label>
        <select id="c" name="c" [(ngModel)]="centerId"><option value="">Todos</option>
          @for (c of centers(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
      <button type="submit" class="btn primary" style="align-self:flex-end">Aplicar</button>
    </form>

    @if (employeeId()) {
      <section aria-labelledby="persona"><h2 id="persona">Jornadas de la persona seleccionada</h2>
        <app-history-days [view]="history()" /></section>
    }

    <app-state [loading]="loading()" [error]="error()" [empty]="data()?.total === 0" emptyText="No hay fichajes en este periodo y ámbito.">
      @if (data(); as p) {
        <div class="table-wrap"><table class="table">
          <caption class="sr-only">Fichajes originales</caption>
          <thead><tr><th scope="col">Fecha y hora (zona del centro)</th><th scope="col">Persona</th><th scope="col">Acción</th><th scope="col">Centro</th><th scope="col">Origen</th></tr></thead>
          <tbody>@for (e of p.items; track e.id) {
            <tr><td class="mono nowrap">{{ dt(e.at, e.tz) }} <span class="muted small">{{ e.tz }}</span></td><td>{{ e.employeeName }}</td>
              <td>{{ actions[e.action] }}</td><td>{{ e.centerName }}</td>
              <td><span class="badge" [class.info]="e.source === 'QUIOSCO'">{{ e.source === 'QUIOSCO' ? 'Quiosco' : e.source === 'WEB' ? 'Web' : 'Offline' }}</span></td></tr>
          }</tbody></table></div>
        <div style="margin-top:.75rem"><app-pager [page]="p.page" [size]="p.size" [total]="p.total" (go)="goto($event)" /></div>
      }
    </app-state>`,
})
export class AttendanceList implements OnInit {
  readonly employeeId = input<string>();
  private readonly api = inject(Api);
  readonly data = signal<Page<EventView> | null>(null);
  readonly history = signal<HistoryView | null>(null);
  readonly centers = signal<Center[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly actions = ACTION_LABEL;
  readonly dt = dateTimeIn;
  from = ''; to = ''; centerId = '';
  private page = 0;

  ngOnInit(): void {
    const today = new Date(); const start = new Date(); start.setDate(today.getDate() - 7);
    this.from = isoDate(start); this.to = isoDate(today);
    this.api.get<Center[]>('/centers').then(c => this.centers.set(c)).catch(() => this.centers.set([]));
    void this.load();
  }

  search(): void { this.page = 0; void this.load(); }
  goto(p: number): void { this.page = p; void this.load(); }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.data.set(await this.api.get<Page<EventView>>('/attendance/events',
        { from: this.from, to: this.to, centerId: this.centerId, employeeId: this.employeeId(), page: this.page, size: 50 }));
      if (this.employeeId()) {
        this.history.set(await this.api.get<HistoryView>('/attendance/history',
          { employeeId: this.employeeId(), from: this.from, to: this.to }));
      }
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se han podido cargar los fichajes.'));
    } finally {
      this.loading.set(false);
    }
  }
}
