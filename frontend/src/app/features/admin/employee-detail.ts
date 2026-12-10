import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { isoDate } from '../../core/format';
import { AccountCreated, Center, EmployeeDetail, HistoryView, Team } from '../../core/models';
import { Session } from '../../core/session';
import { Toasts, messageOf } from '../../core/toast';
import { HistoryDays } from '../../ui/history-days';
import { PageHeader } from '../../ui/page-header';
import { State } from '../../ui/state';

type Panel = null | 'baja' | 'reingreso' | 'traslado';

@Component({
  selector: 'app-employee-detail',
  imports: [ReactiveFormsModule, RouterLink, State, PageHeader, HistoryDays],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-state [loading]="loading()" [error]="error()">
      @if (d(); as e) {
        <app-page-header [title]="e.summary.displayName" [subtitle]="'Código ' + e.summary.code">
          <a class="btn" routerLink="/personal">Volver</a>
        </app-page-header>

        <div class="grid cols-2">
          <section class="card" aria-labelledby="datos">
            <h2 id="datos">Datos</h2>
            <dl class="stack small" style="margin:0">
              <div><dt class="muted">Estado</dt><dd style="margin:0"><span class="badge" [class.ok]="e.summary.status === 'ACTIVO'" [class.warn]="e.summary.status !== 'ACTIVO'">{{ e.summary.status === 'ACTIVO' ? 'Activo' : 'De baja' }}</span></dd></div>
              <div><dt class="muted">Centro</dt><dd style="margin:0">{{ e.summary.centerName ?? '—' }}</dd></div>
              <div><dt class="muted">Equipo</dt><dd style="margin:0">{{ e.summary.teamName ?? '—' }}</dd></div>
              @if (e.weeklyMinutes !== null) { <div><dt class="muted">Jornada pactada</dt><dd style="margin:0">{{ e.weeklyMinutes / 60 }} h/semana · {{ e.modality }}</dd></div> }
              <div><dt class="muted">Acceso</dt><dd style="margin:0">{{ e.summary.hasAccount ? 'Tiene cuenta web' : 'Solo quiosco' }}</dd></div>
            </dl>
          </section>
          <section class="card" aria-labelledby="periodos">
            <h2 id="periodos">Periodos de empleo</h2>
            <ul class="small" style="padding-left:1.1rem;margin:0">
              @for (p of e.periods; track p.id) {
                <li>{{ p.startDate }} → {{ p.endDateExcl ? 'hasta ' + p.endDateExcl + ' (excl.)' : 'en curso' }}
                  @if (p.endReason) { <span class="muted"> · {{ p.endReason }}</span> }</li>
              }
            </ul>
          </section>
        </div>

        <section class="card" style="margin-top:1rem" aria-labelledby="acciones">
          <h2 id="acciones">Acciones</h2>
          <div class="row">
            @if (canManage()) {
              @if (e.summary.status === 'ACTIVO') {
                <button type="button" class="btn" (click)="open('traslado')">Trasladar</button>
                @if (!e.summary.hasAccount) { <button type="button" class="btn" (click)="createAccount()">Crear cuenta web</button> }
                <button type="button" class="btn danger" (click)="open('baja')">Dar de baja</button>
              } @else { <button type="button" class="btn primary" (click)="open('reingreso')">Reincorporar</button> }
            }
            <a class="btn" routerLink="/fichajes" [queryParams]="{ employeeId: e.summary.id }">Ver fichajes</a>
          </div>

          @if (account(); as a) {
            <div class="alert warn" role="alert" style="margin-top:1rem"><div>
              <strong>Entrega estos datos a la persona ahora: no se volverán a mostrar.</strong><br>
              Usuario: <strong class="mono">{{ a.username }}</strong> · Contraseña temporal: <strong class="mono">{{ a.temporaryPassword }}</strong><br>
              <span class="small">Tendrá que cambiarla al entrar. Tú nunca conoces su contraseña definitiva.</span></div></div>
          }

          @if (panel() === 'baja') {
            <form class="stack" [formGroup]="bajaForm" (ngSubmit)="baja()" style="margin-top:1rem" novalidate>
              <p class="alert warn">La baja finaliza su periodo de empleo y desactiva el quiosco. Sus registros se conservan.</p>
              <div class="field"><label for="b-last">Último día trabajado</label><input id="b-last" type="date" formControlName="lastWorkingDay"></div>
              <div class="field"><label for="b-reason">Motivo (obligatorio)</label><textarea id="b-reason" formControlName="reason" maxlength="300"></textarea></div>
              <div class="row"><button type="submit" class="btn danger" [disabled]="bajaForm.invalid">Confirmar baja</button>
                <button type="button" class="btn" (click)="panel.set(null)">Cancelar</button></div>
            </form>
          }
          @if (panel() === 'reingreso') {
            <form class="stack" [formGroup]="reForm" (ngSubmit)="rehire()" style="margin-top:1rem" novalidate>
              <p class="muted small">Se abre un periodo nuevo del MISMO empleado; el histórico no cambia.</p>
              <div class="field"><label for="r-date">Fecha de reincorporación</label><input id="r-date" type="date" formControlName="startDate"></div>
              <div class="field"><label for="r-center">Centro</label><select id="r-center" formControlName="centerId">
                @for (c of centers(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
              <div class="row"><button type="submit" class="btn primary" [disabled]="reForm.invalid">Reincorporar</button>
                <button type="button" class="btn" (click)="panel.set(null)">Cancelar</button></div>
            </form>
          }
          @if (panel() === 'traslado') {
            <form class="stack" [formGroup]="trForm" (ngSubmit)="transfer()" style="margin-top:1rem" novalidate>
              <p class="muted small">Con una jornada abierta no se puede trasladar: ciérrala antes. El historial anterior conserva su centro.</p>
              <div class="field"><label for="t-date">Fecha efectiva</label><input id="t-date" type="date" formControlName="effectiveDate"></div>
              <div class="field"><label for="t-center">Nuevo centro</label><select id="t-center" formControlName="centerId">
                @for (c of centers(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
              <div class="field"><label for="t-reason">Motivo (obligatorio)</label><textarea id="t-reason" formControlName="reason" maxlength="300"></textarea></div>
              <div class="row"><button type="submit" class="btn primary" [disabled]="trForm.invalid">Trasladar</button>
                <button type="button" class="btn" (click)="panel.set(null)">Cancelar</button></div>
            </form>
          }
        </section>

        <h2 style="margin-top:1.5rem">Últimos 30 días</h2>
        <app-history-days [view]="history()" />
      }
    </app-state>`,
})
export class EmployeeDetailPage implements OnInit {
  readonly id = input.required<string>();
  private readonly api = inject(Api);
  private readonly fb = inject(FormBuilder);
  private readonly toasts = inject(Toasts);
  private readonly session = inject(Session);

  readonly d = signal<EmployeeDetail | null>(null);
  readonly history = signal<HistoryView | null>(null);
  readonly centers = signal<Center[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly panel = signal<Panel>(null);
  readonly account = signal<AccountCreated | null>(null);
  readonly canManage = computed(() => this.session.hasAny('EMPRESA_ADMIN', 'RRHH'));

  private readonly today = isoDate(new Date());
  readonly bajaForm = this.fb.nonNullable.group({ lastWorkingDay: [this.today, Validators.required], reason: ['', [Validators.required, Validators.minLength(3)]] });
  readonly reForm = this.fb.nonNullable.group({ startDate: [this.today, Validators.required], centerId: ['', Validators.required] });
  readonly trForm = this.fb.nonNullable.group({ effectiveDate: [this.today, Validators.required], centerId: ['', Validators.required],
    reason: ['', [Validators.required, Validators.minLength(3)]] });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.d.set(await this.api.get<EmployeeDetail>(`/employees/${this.id()}`));
      this.centers.set(await this.api.get<Center[]>('/centers'));
      const to = new Date();
      const from = new Date(); from.setDate(to.getDate() - 30);
      try { this.history.set(await this.api.get<HistoryView>('/attendance/history',
        { employeeId: this.id(), from: isoDate(from), to: isoDate(to) })); } catch { this.history.set(null); }
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se ha podido cargar la ficha.'));
    } finally {
      this.loading.set(false);
    }
  }

  open(p: Panel): void { this.panel.set(p); this.account.set(null); }

  private async run(action: () => Promise<unknown>, ok: string): Promise<void> {
    try { await action(); this.toasts.ok(ok); this.panel.set(null); await this.load(); } catch (e) { this.toasts.error(e); }
  }

  baja(): Promise<void> { return this.run(() => this.api.post(`/employees/${this.id()}/terminate`, this.bajaForm.getRawValue()), 'Baja registrada.'); }
  rehire(): Promise<void> { return this.run(() => this.api.post(`/employees/${this.id()}/rehire`, this.reForm.getRawValue()), 'Empleado reincorporado.'); }
  transfer(): Promise<void> { return this.run(() => this.api.post(`/employees/${this.id()}/transfer`, this.trForm.getRawValue()), 'Traslado registrado.'); }

  async createAccount(): Promise<void> {
    try {
      this.account.set(await this.api.post<AccountCreated>(`/employees/${this.id()}/account`, {}));
      await this.load();
    } catch (e) { this.toasts.error(e); }
  }
}
