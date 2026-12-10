import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api } from '../../core/api';
import { isoDate } from '../../core/format';
import { AccountCreated, Center, Page, Role, Team, UserView } from '../../core/models';
import { Session } from '../../core/session';
import { Toasts, messageOf } from '../../core/toast';
import { Confirm } from '../../ui/confirm';
import { PageHeader } from '../../ui/page-header';
import { Pager } from '../../ui/pager';
import { State } from '../../ui/state';

type ScopeKind = 'T' | 'C' | 'E' | 'A';
interface RoleMeta { label: string; scopes: ScopeKind[]; external?: boolean; }

/** Espejo informativo de las reglas del servidor (RoleRules). El servidor las vuelve a validar. */
const ROLES: Partial<Record<Role, RoleMeta>> = {
  EMPRESA_ADMIN: { label: 'Administración de la empresa', scopes: ['T'] },
  RRHH: { label: 'Recursos humanos', scopes: ['T', 'C'] },
  RESPONSABLE_CENTRO: { label: 'Responsable de centro', scopes: ['C'] },
  SUPERVISOR: { label: 'Supervisor de equipo', scopes: ['E'] },
  PLANIFICADOR: { label: 'Planificador de turnos', scopes: ['C', 'E'] },
  DIRECCION_LECTURA: { label: 'Dirección (solo indicadores)', scopes: ['T', 'C'] },
  ASESORIA_EXTERNA: { label: 'Asesoría externa', scopes: ['A'], external: true },
  RLT: { label: 'Representación legal de los trabajadores', scopes: ['A'], external: true },
  AUDITOR_INSPECCION: { label: 'Auditor autorizado', scopes: ['A'], external: true },
};
const SCOPE_LABEL: Record<string, string> = { T: 'Toda la empresa', C: 'Centro', E: 'Equipo', A: 'Autorizado (centro y periodo)', P: 'Solo lo propio' };

@Component({
  selector: 'app-users',
  imports: [ReactiveFormsModule, State, PageHeader, Pager],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Usuarios y roles" subtitle="Quién entra, con qué rol y hasta dónde llega. Las contraseñas las gestiona el proveedor de identidad." />

    @if (created(); as a) {
      <div class="alert warn" role="alert" style="margin-bottom:1rem"><div>
        <strong>Entrega estos datos ahora: no se volverán a mostrar.</strong><br>
        Usuario <strong class="mono">{{ a.username }}</strong> · contraseña temporal <strong class="mono">{{ a.temporaryPassword }}</strong>
        <div class="small">Deberá cambiarla al entrar. Quien tenga un perfil de gestión además tendrá que activar el segundo factor.</div>
        <button type="button" class="btn small" style="margin-top:.5rem" (click)="created.set(null)">Ya los he entregado</button></div></div>
    }

    <app-state [loading]="loading()" [error]="error()" [empty]="data()?.total === 0" emptyText="No hay cuentas en tu ámbito.">
      @if (data(); as p) {
        <div class="stack">
          @for (u of p.items; track u.membershipId) {
            <section class="card" [attr.aria-label]="u.username">
              <div class="row between">
                <div><h2 style="margin:0">{{ u.employeeName ?? u.username }}</h2>
                  <span class="muted small mono">{{ u.username }}</span></div>
                <div class="row">
                  <button type="button" class="btn small" (click)="reset(u)">Reiniciar contraseña</button>
                  <button type="button" class="btn small danger" (click)="revoke(u)">Revocar acceso</button>
                </div>
              </div>
              <div class="row" style="margin-top:.6rem">
                @for (r of u.roles; track r.id) {
                  <span class="badge primary">{{ roleLabel(r.role) }} · {{ scopeLabel(r.scopeType) }}
                    @if (r.validToExcl) { · hasta {{ r.validToExcl }} }
                    <button type="button" class="btn ghost small" style="min-height:24px;padding:0 .3rem" (click)="revokeRole(r.id, r.role)"
                            [attr.aria-label]="'Quitar rol ' + roleLabel(r.role)">×</button></span>
                } @empty { <span class="muted small">Sin roles</span> }
              </div>
            </section>
          }
        </div>
        <div style="margin-top:.75rem"><app-pager [page]="p.page" [size]="p.size" [total]="p.total" (go)="goto($event)" /></div>
      }
    </app-state>

    @if (isAdmin()) {
      <form class="card" [formGroup]="form" (ngSubmit)="invite()" style="margin-top:1.5rem;max-width:720px" novalidate>
        <h2>Invitar a una persona</h2>
        <p class="muted small">Para dar acceso a un trabajador usa «Crear cuenta web» en su ficha de personal.</p>
        <div class="grid cols-2">
          <div class="field"><label for="i-name">Nombre</label><input id="i-name" formControlName="displayName" maxlength="120"></div>
          <div class="field"><label for="i-mail">Correo (opcional)</label><input id="i-mail" type="email" formControlName="email" maxlength="160">
            <span class="hint">Sin correo, el reinicio de contraseña lo hace la administración.</span></div>
          <div class="field"><label for="i-role">Rol</label>
            <select id="i-role" formControlName="role" (change)="roleChanged()">
              @for (r of roleOptions; track r.id) { <option [value]="r.id">{{ r.label }}</option> }</select></div>
          @if (scopes().length > 1) {
            <div class="field"><label for="i-scope">Alcance</label>
              <select id="i-scope" formControlName="scopeType">@for (s of scopes(); track s) { <option [value]="s">{{ scopeLabel(s) }}</option> }</select></div>
          }
          @if (form.controls.scopeType.value === 'C' || form.controls.scopeType.value === 'A') {
            <div class="field"><label for="i-center">Centro</label><select id="i-center" formControlName="scopeId">
              <option value="">Elige…</option>@for (c of centers(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
          }
          @if (form.controls.scopeType.value === 'E') {
            <div class="field"><label for="i-team">Equipo</label><select id="i-team" formControlName="scopeId">
              <option value="">Elige…</option>@for (t of teams(); track t.id) { <option [value]="t.id">{{ t.centerName }} · {{ t.name }}</option> }</select></div>
          }
          @if (external()) {
            <div class="field"><label for="i-from">Acceso desde</label><input id="i-from" type="date" formControlName="validFrom"></div>
            <div class="field"><label for="i-to">Hasta (excluido)</label><input id="i-to" type="date" formControlName="validToExcl">
              <span class="hint">Los terceros tienen siempre un periodo y se pueden revocar.</span></div>
          }
        </div>
        <button type="submit" class="btn primary" [disabled]="form.invalid || busy()">Crear acceso</button>
      </form>
    }`,
})
export class Users {
  private readonly api = inject(Api);
  private readonly fb = inject(FormBuilder);
  private readonly toasts = inject(Toasts);
  private readonly confirm = inject(Confirm);
  private readonly session = inject(Session);

  readonly data = signal<Page<UserView> | null>(null);
  readonly centers = signal<Center[]>([]);
  readonly teams = signal<Team[]>([]);
  readonly created = signal<AccountCreated | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  readonly isAdmin = computed(() => this.session.hasAny('EMPRESA_ADMIN'));
  readonly roleOptions = (Object.keys(ROLES) as Role[]).map(id => ({ id, label: ROLES[id]!.label }));
  private page = 0;

  readonly form = this.fb.nonNullable.group({
    displayName: ['', [Validators.required, Validators.maxLength(120)]], email: [''],
    role: ['RRHH' as Role, Validators.required], scopeType: ['T' as ScopeKind], scopeId: [''],
    validFrom: [isoDate(new Date())], validToExcl: [''],
  });
  readonly scopes = signal<ScopeKind[]>(['T', 'C']);
  readonly external = signal(false);

  constructor() {
    void this.load();
    this.api.get<Center[]>('/centers').then(c => this.centers.set(c)).catch(() => undefined);
    this.api.get<Team[]>('/teams').then(t => this.teams.set(t)).catch(() => undefined);
  }

  roleLabel(r: Role): string { return ROLES[r]?.label ?? (r === 'TRABAJADOR' ? 'Trabajador' : r); }
  scopeLabel(s: string): string { return SCOPE_LABEL[s] ?? s; }

  roleChanged(): void {
    const meta = ROLES[this.form.controls.role.value]!;
    this.scopes.set(meta.scopes);
    this.external.set(!!meta.external);
    this.form.patchValue({ scopeType: meta.scopes[0], scopeId: '' });
  }

  goto(p: number): void { this.page = p; void this.load(); }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.data.set(await this.api.get<Page<UserView>>('/users', { page: this.page, size: 25 }));
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se han podido cargar las cuentas.'));
    } finally {
      this.loading.set(false);
    }
  }

  async invite(): Promise<void> {
    const v = this.form.getRawValue();
    this.busy.set(true);
    try {
      this.created.set(await this.api.post<AccountCreated>('/users', {
        displayName: v.displayName.trim(), email: v.email.trim() || null, role: v.role, scopeType: v.scopeType,
        scopeId: v.scopeId || null, validFrom: this.external() ? v.validFrom : null, validToExcl: this.external() ? v.validToExcl || null : null,
      }));
      this.form.patchValue({ displayName: '', email: '' });
      await this.load();
    } catch (e) { this.toasts.error(e); } finally { this.busy.set(false); }
  }

  async reset(u: UserView): Promise<void> {
    const r = await this.confirm.ask({ title: 'Reiniciar contraseña', confirmLabel: 'Generar contraseña temporal',
      message: `Se generará una contraseña temporal para ${u.username} y se cerrarán sus sesiones. Tendrá que cambiarla al entrar.` });
    if (!r.ok) return;
    try {
      const out = await this.api.post<{ temporaryPassword: string }>(`/users/${u.membershipId}/reset-credentials`);
      this.created.set({ membershipId: u.membershipId, username: u.username, temporaryPassword: out.temporaryPassword });
    } catch (e) { this.toasts.error(e); }
  }

  async revoke(u: UserView): Promise<void> {
    const r = await this.confirm.ask({ title: 'Revocar acceso', danger: true, confirmLabel: 'Revocar',
      message: `${u.username} dejará de poder entrar a esta empresa de inmediato. Sus registros se conservan.` });
    if (!r.ok) return;
    try { await this.api.post(`/users/${u.membershipId}/revoke`); this.toasts.ok('Acceso revocado.'); await this.load(); }
    catch (e) { this.toasts.error(e); }
  }

  async revokeRole(id: string, role: Role): Promise<void> {
    const r = await this.confirm.ask({ title: 'Quitar rol', danger: true, confirmLabel: 'Quitar',
      message: `Se retirará el rol «${this.roleLabel(role)}». Surte efecto en la siguiente petición.` });
    if (!r.ok) return;
    try { await this.api.delete(`/roles/${id}`); this.toasts.ok('Rol retirado.'); await this.load(); }
    catch (e) { this.toasts.error(e); }
  }
}
