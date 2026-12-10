import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { Dashboard } from '../../core/models';
import { Session } from '../../core/session';
import { messageOf } from '../../core/toast';
import { PageHeader } from '../../ui/page-header';
import { State } from '../../ui/state';

@Component({
  selector: 'app-admin-dashboard',
  imports: [RouterLink, State, PageHeader],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Panel" subtitle="Estado de tu equipo ahora mismo, solo con las personas de tu ámbito." />
    <app-state [loading]="loading()" [error]="error()">
      @if (d(); as v) {
        @if (v.licenseWarning; as w) { <div class="alert warn" role="alert" style="margin-bottom:1rem">{{ w }}</div> }
        <div class="grid cols-3">
          <div class="card kpi"><span class="value">{{ v.activeEmployees }}</span><span class="label">Empleados activos</span></div>
          <div class="card kpi"><span class="value">{{ v.working }}</span><span class="label">Trabajando ahora</span></div>
          <div class="card kpi"><span class="value">{{ v.onBreak }}</span><span class="label">En pausa</span></div>
          <div class="card kpi">
            <span class="value" [style.color]="v.anomalousOpen > 0 ? 'var(--danger)' : 'inherit'">{{ v.anomalousOpen }}</span>
            <span class="label">Jornadas abiertas más de {{ v.openThresholdHours }} h</span>
            @if (v.anomalousOpen > 0) { <a class="small" routerLink="/fichajes">Revisar fichajes</a> }
          </div>
        </div>
        <p class="muted small" style="margin-top:1rem">
          Calculado el {{ at(v.computedAt) }}. «Trabajando» indica el estado del fichaje, no la presencia física: nadie
          figura como ausente solo por no tener turno previsto.
        </p>
      }
    </app-state>`,
})
export class AdminDashboard {
  private readonly api = inject(Api);
  readonly session = inject(Session);
  readonly d = signal<Dashboard | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);

  constructor() {
    this.api.get<Dashboard>('/dashboard').then(v => this.d.set(v))
      .catch(e => this.error.set(messageOf(e, 'No se ha podido cargar el panel.')))
      .finally(() => this.loading.set(false));
  }

  at(iso: string): string {
    return new Intl.DateTimeFormat('es-ES', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
  }
}
