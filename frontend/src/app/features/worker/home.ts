import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { ACTION_LABEL, STATE_LABEL, duration, timeIn, uuid } from '../../core/format';
import { Action, MeView, PunchResponse } from '../../core/models';
import { messageOf } from '../../core/toast';
import { Icon } from '../../ui/icon';
import { State } from '../../ui/state';

type Phase = 'idle' | 'sending' | 'confirmed' | 'pending' | 'error';

/**
 * «Mi jornada». Reglas de la especificación (§6.1): no se muestra éxito antes de la
 * respuesta del servidor; se distinguen error, pendiente y confirmado; la hora mostrada
 * es la que fijó el servidor. Un reintento tras un corte reutiliza la MISMA clave de
 * idempotencia, de modo que un doble toque nunca crea dos fichajes.
 */
@Component({
  selector: 'app-worker-home',
  imports: [State, Icon, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="sr-only">Mi jornada</h1>
    <app-state [loading]="loading()" [error]="error()">
      @if (me(); as m) {
        <div class="stack">
          <section class="card" aria-labelledby="estado">
            <p class="muted small" style="margin:0">Hola, {{ m.employeeName }}</p>
            <h2 id="estado" style="font-size:2rem;margin:.25rem 0">
              <span class="badge" [class.ok]="m.state === 'TRABAJANDO'" [class.warn]="m.state === 'PAUSA'" style="font-size:1rem">
                {{ stateLabel[m.state] }}
              </span>
            </h2>
            @if (m.lastEvent; as e) {
              <p class="muted" style="margin:0">
                Último registro: <strong>{{ actionLabel[e.action] }}</strong> a las
                <strong class="mono">{{ time(e.at, e.tz) }}</strong> ({{ e.tz }}) · {{ e.centerName }}
              </p>
            } @else {
              <p class="muted" style="margin:0">Aún no hay registros.</p>
            }
            <p style="margin:.75rem 0 0">
              Tiempo trabajado hoy: <strong class="mono" style="font-size:1.4rem">{{ worked() }}</strong>
              <span class="muted small"> (orientativo; el total definitivo se calcula al cerrar la jornada)</span>
            </p>
          </section>

          @if (m.centers.length > 1 && m.state === 'FUERA') {
            <div class="field" style="margin:0">
              <label for="centro">Centro donde vas a trabajar</label>
              <select id="centro" [value]="center()" (change)="center.set($any($event.target).value)">
                @for (c of m.centers; track c.id) { <option [value]="c.id">{{ c.name }}</option> }
              </select>
            </div>
          }

          <div class="punch-grid" role="group" aria-label="Acciones de fichaje">
            @for (a of m.nextActions; track a) {
              <button type="button" class="btn btn-punch" [class]="'btn btn-punch ' + css[a]"
                      [disabled]="phase() === 'sending' || !center()" (click)="punch(a)">
                <app-icon [name]="icon[a]" [size]="34" />
                {{ buttonLabel[a] }}
              </button>
            }
          </div>

          <div aria-live="assertive" aria-atomic="true">
            @switch (phase()) {
              @case ('sending') { <div class="alert info" role="status">Registrando… espera la confirmación.</div> }
              @case ('confirmed') {
                @if (result(); as r) {
                  <div class="alert ok" role="status">
                    <app-icon name="check" />
                    <span><strong>{{ actionLabel[lastAction()!] }} registrada</strong> a las
                      <strong class="mono">{{ time(r.occurredAt, r.centerTz, true) }}</strong> ({{ r.centerTz }}).
                      Referencia <strong class="mono">{{ r.reference }}</strong>.</span>
                  </div>
                }
              }
              @case ('pending') {
                <div class="alert warn" role="alert"><app-icon name="alert" />
                  <span><strong>No se ha podido confirmar.</strong> No hay conexión con el servidor, así que todavía no
                  consta ningún registro. Pulsa de nuevo para reintentar: no se duplicará.</span></div>
              }
              @case ('error') { <div class="alert danger" role="alert"><app-icon name="alert" /><span>{{ errorText() }}</span></div> }
            }
          </div>

          <p class="muted small">
            Si te has equivocado o olvidaste fichar, no puedes borrar el registro: se corrige mediante una solicitud
            que revisa otra persona. <a routerLink="/historial">Ver mi historial</a>.
          </p>
        </div>
      }
    </app-state>`,
})
export class WorkerHome {
  private readonly api = inject(Api);

  readonly me = signal<MeView | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly phase = signal<Phase>('idle');
  readonly result = signal<PunchResponse | null>(null);
  readonly lastAction = signal<Action | null>(null);
  readonly errorText = signal('');
  readonly center = signal('');
  private readonly now = signal(Date.now());
  private pendingKey: { action: Action; key: string } | null = null;

  readonly stateLabel = STATE_LABEL;
  readonly actionLabel = ACTION_LABEL;
  readonly buttonLabel: Record<Action, string> = { ENTRADA: 'Entrar', INICIO_PAUSA: 'Iniciar pausa', FIN_PAUSA: 'Finalizar pausa', SALIDA: 'Salir' };
  readonly css: Record<Action, string> = { ENTRADA: 'enter', INICIO_PAUSA: 'pause', FIN_PAUSA: 'resume', SALIDA: 'exit' };
  readonly icon: Record<Action, 'play' | 'pause' | 'stop'> = { ENTRADA: 'play', INICIO_PAUSA: 'pause', FIN_PAUSA: 'play', SALIDA: 'stop' };
  readonly time = timeIn;

  readonly worked = computed(() => {
    const m = this.me();
    if (!m) return '';
    const extra = m.state === 'TRABAJANDO' ? Math.max(0, (this.now() - new Date(m.serverTime).getTime()) / 1000) : 0;
    return duration(m.workedSecondsToday + extra, true);
  });

  constructor() {
    const t = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(t));
    void this.refresh();
  }

  async refresh(): Promise<void> {
    try {
      const m = await this.api.get<MeView>('/attendance/me');
      this.me.set(m);
      this.center.set(m.openCenterId ?? (this.center() || m.centers[0]?.id || ''));
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se ha podido cargar tu jornada.'));
    } finally {
      this.loading.set(false);
    }
  }

  async punch(action: Action): Promise<void> {
    const m = this.me();
    if (!m || this.phase() === 'sending') return;
    // Mismo gesto reintentado = misma clave: el servidor devuelve el evento original.
    const key = this.pendingKey?.action === action ? this.pendingKey.key : uuid();
    this.pendingKey = { action, key };
    this.phase.set('sending');
    this.lastAction.set(action);
    try {
      const res = await this.api.post<PunchResponse>('/attendance/events', {
        employeeId: m.employeeId, centerId: m.openCenterId ?? this.center(), action, idempotencyKey: key, source: 'WEB',
      });
      this.pendingKey = null;
      this.result.set(res);
      this.phase.set('confirmed');
      await this.refresh();
    } catch (e) {
      if (e instanceof HttpErrorResponse && e.status === 0) {
        this.phase.set('pending');          // conserva la clave para reintentar sin duplicar
      } else {
        this.pendingKey = null;
        this.errorText.set(messageOf(e));
        this.phase.set('error');
        await this.refresh();               // el estado mostrado puede haber cambiado
      }
    }
  }
}
