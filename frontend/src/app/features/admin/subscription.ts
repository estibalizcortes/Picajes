import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Api } from '../../core/api';
import { Subscription } from '../../core/models';
import { messageOf } from '../../core/toast';
import { PageHeader } from '../../ui/page-header';
import { State } from '../../ui/state';

const STATUS_TEXT: Record<string, { label: string; cls: string; help: string }> = {
  TRIAL: { label: 'Periodo de prueba', cls: 'info', help: 'Disfrutas de las funciones del plan durante la prueba.' },
  ACTIVE: { label: 'Activa', cls: 'ok', help: 'Todo funciona con normalidad.' },
  GRACE: { label: 'En gracia', cls: 'warn', help: 'La suscripción ha vencido. Mantienes tus funciones, pero no se admiten altas por encima del cupo.' },
  RESTRICTED: { label: 'Restringida', cls: 'danger', help: 'Sigues fichando y exportando registros; no se admiten altas ni funciones nuevas.' },
  CANCELLED: { label: 'Cancelada', cls: 'danger', help: 'Servicio cerrado: solo lectura y exportación de registros.' },
};
const FEATURE: Record<string, string> = {
  FICHAJE: 'Fichaje', HISTORIAL: 'Historial', CORRECCIONES: 'Correcciones', EXPORT_LEGAL: 'Exportación de registros', QUIOSCO: 'Quiosco',
  TURNOS: 'Turnos', VACACIONES: 'Vacaciones', BOLSA: 'Bolsa de horas', INFORMES_AVANZADOS: 'Informes avanzados',
  ROLES_PERSONALIZADOS: 'Roles personalizados', MULTICENTRO_AVANZADO: 'Multicentro avanzado', INFORMES_AGREGADOS: 'Informes agregados',
};

@Component({
  selector: 'app-subscription',
  imports: [State, PageHeader],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Suscripción" subtitle="Tu plan, tu uso y lo que incluye." />
    <app-state [loading]="loading()" [error]="error()">
      @if (s(); as v) {
        @if (v.message) { <div class="alert warn" role="alert" style="margin-bottom:1rem">{{ v.message }}</div> }
        <div class="grid cols-2">
          <section class="card" aria-labelledby="plan">
            <h2 id="plan">Plan {{ v.planCode }}</h2>
            <p><span class="badge" [class]="'badge ' + st(v.status).cls">{{ st(v.status).label }}</span></p>
            <p class="muted">{{ st(v.status).help }}</p>
            @if (v.validUntil) { <p class="small">Vigente hasta <strong>{{ v.validUntil }}</strong>@if (v.graceUntil) { · gracia hasta {{ v.graceUntil }} }</p> }
            <p class="muted small">Para cambiar de plan o cancelar, ponte en contacto con nosotros: el cambio lo confirma la propietaria del servicio.</p>
          </section>
          <section class="card" aria-labelledby="uso">
            <h2 id="uso">Uso</h2>
            <label for="u1" class="small">Empleados activos: {{ v.activeEmployees }} de {{ v.maxEmployees }}</label>
            <progress id="u1" [value]="v.activeEmployees" [max]="v.maxEmployees" style="width:100%"></progress>
            <label for="u2" class="small" style="display:block;margin-top:.75rem">Centros activos: {{ v.activeCenters }} de {{ v.maxCenters }}</label>
            <progress id="u2" [value]="v.activeCenters" [max]="v.maxCenters" style="width:100%"></progress>
            <p class="small muted" style="margin-top:.75rem">Terminales de quiosco: hasta {{ v.maxTerminalsPerCenter }} por centro.</p>
          </section>
        </div>
        <section class="card" style="margin-top:1rem" aria-labelledby="inc">
          <h2 id="inc">Incluye</h2>
          <div class="row">@for (f of v.features; track f) { <span class="badge primary">{{ label(f) }}</span> }</div>
        </section>
      }
    </app-state>`,
})
export class SubscriptionPage {
  private readonly api = inject(Api);
  readonly s = signal<Subscription | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  st(status: string) { return STATUS_TEXT[status] ?? STATUS_TEXT['ACTIVE']; }
  label(f: string): string { return FEATURE[f] ?? f; }

  constructor() {
    this.api.get<Subscription>('/subscription').then(v => this.s.set(v))
      .catch(e => this.error.set(messageOf(e, 'No se ha podido cargar la suscripción.')))
      .finally(() => this.loading.set(false));
  }
}
