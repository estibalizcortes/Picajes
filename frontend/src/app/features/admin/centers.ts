import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api } from '../../core/api';
import { Center, Team } from '../../core/models';
import { Toasts, messageOf } from '../../core/toast';
import { Confirm } from '../../ui/confirm';
import { PageHeader } from '../../ui/page-header';
import { State } from '../../ui/state';

@Component({
  selector: 'app-centers',
  imports: [ReactiveFormsModule, State, PageHeader],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Centros y equipos" subtitle="Un centro con historial no se elimina: se archiva." />
    <app-state [loading]="loading()" [error]="error()" [empty]="centers().length === 0" emptyText="Aún no hay centros. Crea el primero.">
      <div class="grid cols-2">
        @for (c of centers(); track c.id) {
          <section class="card" [attr.aria-label]="c.name">
            <div class="row between"><h2 style="margin:0">{{ c.name }}</h2>
              <span class="badge" [class.ok]="c.status === 'ACTIVO'">{{ c.status === 'ACTIVO' ? 'Activo' : 'Archivado' }}</span></div>
            <p class="muted small">Código <span class="mono">{{ c.code }}</span> · Zona {{ c.tz }}</p>
            <h3>Equipos</h3>
            <ul class="small" style="padding-left:1.1rem;margin:0 0 .75rem">
              @for (t of teamsOf(c.id); track t.id) { <li>{{ t.name }}</li> } @empty { <li class="muted">Sin equipos</li> }
            </ul>
            @if (c.status === 'ACTIVO') { <button type="button" class="btn small" (click)="archive(c)">Archivar centro</button> }
          </section>
        }
      </div>
    </app-state>

    <div class="grid cols-2" style="margin-top:1.5rem">
      <form class="card" [formGroup]="centerForm" (ngSubmit)="addCenter()" novalidate>
        <h2>Nuevo centro</h2>
        <div class="field"><label for="cc">Código</label><input id="cc" formControlName="code" maxlength="32"></div>
        <div class="field"><label for="cn">Nombre</label><input id="cn" formControlName="name" maxlength="120"></div>
        <div class="field"><label for="ct">Zona horaria (IANA)</label><input id="ct" formControlName="tz" list="zonas" maxlength="64">
          <datalist id="zonas"><option value="Europe/Madrid"></option><option value="Atlantic/Canary"></option></datalist></div>
        <button type="submit" class="btn primary" [disabled]="centerForm.invalid">Crear centro</button>
      </form>
      <form class="card" [formGroup]="teamForm" (ngSubmit)="addTeam()" novalidate>
        <h2>Nuevo equipo</h2>
        <div class="field"><label for="tc">Centro</label><select id="tc" formControlName="centerId">
          <option value="" disabled>Elige un centro</option>
          @for (c of activeCenters(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
        <div class="field"><label for="tn">Nombre del equipo</label><input id="tn" formControlName="name" maxlength="120"></div>
        <button type="submit" class="btn primary" [disabled]="teamForm.invalid">Crear equipo</button>
      </form>
    </div>`,
})
export class Centers {
  private readonly api = inject(Api);
  private readonly fb = inject(FormBuilder);
  private readonly toasts = inject(Toasts);
  private readonly confirm = inject(Confirm);
  readonly centers = signal<Center[]>([]);
  readonly teams = signal<Team[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly centerForm = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9._-]{1,32}$/)]],
    name: ['', Validators.required], tz: ['Europe/Madrid', Validators.required] });
  readonly teamForm = this.fb.nonNullable.group({ centerId: ['', Validators.required], name: ['', Validators.required] });

  constructor() { void this.load(); }

  teamsOf(centerId: string): Team[] { return this.teams().filter(t => t.centerId === centerId); }
  activeCenters(): Center[] { return this.centers().filter(c => c.status === 'ACTIVO'); }

  async load(): Promise<void> {
    try {
      this.centers.set(await this.api.get<Center[]>('/centers', { includeArchived: true }));
      this.teams.set(await this.api.get<Team[]>('/teams'));
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se han podido cargar los centros.'));
    } finally {
      this.loading.set(false);
    }
  }

  async addCenter(): Promise<void> {
    try { await this.api.post('/centers', this.centerForm.getRawValue()); this.toasts.ok('Centro creado.');
      this.centerForm.reset({ code: '', name: '', tz: 'Europe/Madrid' }); await this.load(); } catch (e) { this.toasts.error(e); }
  }

  async addTeam(): Promise<void> {
    try { await this.api.post('/teams', this.teamForm.getRawValue()); this.toasts.ok('Equipo creado.');
      this.teamForm.reset({ centerId: '', name: '' }); await this.load(); } catch (e) { this.toasts.error(e); }
  }

  async archive(c: Center): Promise<void> {
    const r = await this.confirm.ask({ title: `Archivar «${c.name}»`, confirmLabel: 'Archivar', danger: true,
      message: 'El centro dejará de aceptar altas y fichajes. Su historial se conserva. Solo es posible si no tiene personal activo.' });
    if (!r.ok) return;
    try { await this.api.post(`/centers/${c.id}/archive`); this.toasts.ok('Centro archivado.'); await this.load(); } catch (e) { this.toasts.error(e); }
  }
}
