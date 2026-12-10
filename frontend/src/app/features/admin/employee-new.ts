import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { isoDate } from '../../core/format';
import { Center, EmployeeSummary, Team } from '../../core/models';
import { Toasts } from '../../core/toast';
import { PageHeader } from '../../ui/page-header';

@Component({
  selector: 'app-employee-new',
  imports: [ReactiveFormsModule, RouterLink, PageHeader],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Nuevo empleado" subtitle="El correo es opcional: puede fichar solo con código y PIN en el quiosco." />
    <form class="card" [formGroup]="form" (ngSubmit)="save()" style="max-width:640px" novalidate>
      <div class="grid cols-2">
        <div class="field"><label for="code">Código de empleado</label>
          <input id="code" formControlName="code" maxlength="32" [attr.aria-invalid]="bad('code')">
          <span class="hint">Letras, números, punto, guion. Único en tu empresa.</span>
          @if (bad('code')) { <span class="error">Código no válido.</span> }</div>
        <div class="field"><label for="name">Nombre visible</label>
          <input id="name" formControlName="displayName" maxlength="120" autocomplete="off" [attr.aria-invalid]="bad('displayName')">
          @if (bad('displayName')) { <span class="error">Indica el nombre.</span> }</div>
        <div class="field"><label for="start">Fecha de alta</label>
          <input id="start" type="date" formControlName="startDate"></div>
        <div class="field"><label for="hours">Horas pactadas por semana (opcional)</label>
          <input id="hours" type="number" step="0.25" min="0" max="168" formControlName="hours">
          <span class="hint">Déjalo vacío si el horario varía según el cuadrante.</span></div>
        <div class="field"><label for="center">Centro</label>
          <select id="center" formControlName="centerId" (change)="loadTeams()">
            <option value="" disabled>Elige un centro</option>@for (c of centers(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
        <div class="field"><label for="team">Equipo (opcional)</label>
          <select id="team" formControlName="teamId"><option value="">Sin equipo</option>
            @for (t of teams(); track t.id) { <option [value]="t.id">{{ t.name }}</option> }</select></div>
        <div class="field"><label for="mod">Modalidad</label>
          <select id="mod" formControlName="modality"><option value="PRESENCIAL">Presencial</option>
            <option value="TELETRABAJO">Teletrabajo</option><option value="MIXTA">Mixta</option></select></div>
      </div>
      <div class="row">
        <button type="submit" class="btn primary" [disabled]="form.invalid || saving()">Dar de alta</button>
        <a class="btn" routerLink="/personal">Cancelar</a>
      </div>
    </form>`,
})
export class EmployeeNew {
  private readonly api = inject(Api);
  private readonly fb = inject(FormBuilder);
  private readonly router = inject(Router);
  private readonly toasts = inject(Toasts);
  readonly centers = signal<Center[]>([]);
  readonly teams = signal<Team[]>([]);
  readonly saving = signal(false);

  readonly form = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9._-]{1,32}$/)]],
    displayName: ['', [Validators.required, Validators.maxLength(120)]],
    startDate: [isoDate(new Date()), Validators.required],
    hours: [null as number | null],
    centerId: ['', Validators.required],
    teamId: [''],
    modality: ['PRESENCIAL'],
  });

  constructor() {
    this.api.get<Center[]>('/centers').then(c => {
      this.centers.set(c);
      if (c.length === 1) { this.form.patchValue({ centerId: c[0].id }); void this.loadTeams(); }
    });
  }

  bad(name: 'code' | 'displayName'): boolean { const c = this.form.controls[name]; return c.invalid && c.touched; }

  async loadTeams(): Promise<void> {
    this.form.patchValue({ teamId: '' });
    const id = this.form.controls.centerId.value;
    this.teams.set(id ? await this.api.get<Team[]>('/teams', { centerId: id }) : []);
  }

  async save(): Promise<void> {
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const e = await this.api.post<EmployeeSummary>('/employees', {
        code: v.code.trim(), displayName: v.displayName.trim(), startDate: v.startDate, centerId: v.centerId,
        teamId: v.teamId || null, modality: v.modality,
        weeklyMinutes: v.hours === null || v.hours === undefined ? null : Math.round(v.hours * 60),
      });
      this.toasts.ok(`${e.displayName} dado de alta.`);
      void this.router.navigate(['/personal', e.id]);
    } catch (err) {
      this.toasts.error(err);
    } finally {
      this.saving.set(false);
    }
  }
}
