import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { BRAND } from '../brand';
import { MENU } from '../core/menu';
import { Role } from '../core/models';
import { Session } from '../core/session';
import { Theme } from '../core/theme';
import { Icon } from '../ui/icon';

const ROLE_LABEL: Record<Role, string> = {
  EMPRESA_ADMIN: 'Administración', RRHH: 'Recursos humanos', RESPONSABLE_CENTRO: 'Responsable de centro',
  SUPERVISOR: 'Supervisor', PLANIFICADOR: 'Planificador', TRABAJADOR: 'Trabajador', ASESORIA_EXTERNA: 'Asesoría',
  RLT: 'Representación legal', AUDITOR_INSPECCION: 'Auditor', DIRECCION_LECTURA: 'Dirección', PERSONALIZADO: 'Rol personalizado',
};

@Component({
  selector: 'app-shell',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: [`
    :host { display: block; }
    header { position: sticky; top: 0; z-index: 40; height: var(--header-h); display: flex; align-items: center; gap: .75rem;
      padding: 0 1rem; background: var(--surface); border-bottom: 1px solid var(--border); }
    .brand { display: flex; align-items: center; gap: .6rem; font-weight: 800; color: var(--text); text-decoration: none; font-size: 1.1rem; }
    .brand .logo { width: 32px; height: 32px; border-radius: 9px; background: var(--primary); color: var(--on-primary);
      display: grid; place-items: center; }
    .layout { display: block; }
    nav.side { display: none; }
    main { padding: 1.25rem 1rem calc(var(--tab-h) + 1.5rem); max-width: 1180px; margin: 0 auto; }
    nav.tabs { position: fixed; left: 0; right: 0; bottom: 0; height: var(--tab-h); display: grid; grid-auto-flow: column;
      grid-auto-columns: 1fr; background: var(--surface); border-top: 1px solid var(--border); z-index: 40;
      padding-bottom: env(safe-area-inset-bottom); }
    nav.tabs a, nav.tabs summary { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: .15rem;
      color: var(--muted); text-decoration: none; font-size: .75rem; font-weight: 700; list-style: none; cursor: pointer; min-height: 48px; }
    nav.tabs a.active { color: var(--primary); }
    nav.tabs summary::-webkit-details-marker { display: none; }
    details.more { position: relative; display: grid; }
    details.more .sheet { position: absolute; right: .5rem; bottom: calc(var(--tab-h) + .25rem); min-width: 230px; background: var(--surface);
      border: 1px solid var(--border); border-radius: var(--radius); box-shadow: var(--shadow); padding: .4rem; display: flex; flex-direction: column; }
    details.more .sheet a, details.more .sheet button { flex-direction: row; justify-content: flex-start; font-size: 1rem; padding: .7rem .8rem;
      border-radius: 10px; background: transparent; border: 0; color: var(--text); font: 600 1rem var(--font); gap: .6rem; display: flex; align-items: center; }
    .brand span:last-child { white-space: nowrap; }
    .tenant-name { display: none; }
    .sel { max-width: 200px; min-height: 40px; }
    .who { display: none; line-height: 1.2; text-align: right; }
    @media (min-width: 900px) {
      .layout { display: grid; grid-template-columns: var(--nav-w) 1fr; min-height: calc(100vh - var(--header-h)); }
      nav.side { display: flex; flex-direction: column; gap: .25rem; padding: 1rem .75rem; border-right: 1px solid var(--border);
        background: var(--surface); position: sticky; top: var(--header-h); height: calc(100vh - var(--header-h)); overflow: auto; }
      nav.side a { display: flex; align-items: center; gap: .7rem; padding: .7rem .9rem; border-radius: 10px; color: var(--text);
        text-decoration: none; font-weight: 600; }
      nav.side a:hover { background: var(--surface-2); }
      nav.side a.active { background: var(--primary-soft); color: var(--primary); }
      nav.tabs { display: none; }
      main { padding-bottom: 2rem; width: 100%; }
      .who { display: block; }
      .tenant-name { display: inline; }
    }
  `],
  template: `
    <a class="skip-link" href="#contenido">Saltar al contenido</a>
    <header class="no-print">
      <a class="brand" routerLink="/" aria-label="{{ brand.name }}: inicio">
        <span class="logo"><app-icon name="clock" [size]="18" /></span><span>{{ brand.name }}</span>
      </a>
      <span class="spacer"></span>
      @if (session.memberships().length > 1) {
        <label class="sr-only" for="tenant-sel">Empresa activa</label>
        <select id="tenant-sel" class="sel" [value]="session.activeTenantId() ?? ''" (change)="switchTenant($any($event.target).value)">
          @for (m of session.memberships(); track m.tenantId) { <option [value]="m.tenantId">{{ m.name }}</option> }
        </select>
      } @else if (session.active()) {
        <span class="muted small tenant-name">{{ session.active()?.name }}</span>
      }
      <button type="button" class="btn ghost small" (click)="theme.cycle()" [attr.aria-label]="'Tema: ' + themeLabel()">
        <app-icon [name]="theme.choice() === 'dark' ? 'moon' : theme.choice() === 'light' ? 'sun' : 'auto'" />
        <span class="sr-only">Cambiar tema</span>
      </button>
      <div class="who small"><strong>{{ session.username() }}</strong><br><span class="muted">{{ roleText() }}</span></div>
      <button type="button" class="btn small" (click)="session.logout()"><app-icon name="logout" [size]="16" /> Salir</button>
    </header>

    <div class="layout">
      <nav class="side no-print" aria-label="Principal">
        @for (item of menu(); track item.path) {
          <a [routerLink]="item.path" routerLinkActive="active"><app-icon [name]="item.icon" />{{ item.label }}</a>
        }
      </nav>
      <main id="contenido" tabindex="-1"><router-outlet /></main>
    </div>

    <nav class="tabs no-print" aria-label="Principal (móvil)">
      @for (item of primaryTabs(); track item.path) {
        <a [routerLink]="item.path" routerLinkActive="active"><app-icon [name]="item.icon" [size]="24" />{{ item.label }}</a>
      }
      <details class="more">
        <summary><app-icon name="menu" [size]="24" />Más</summary>
        <div class="sheet">
          @for (item of overflow(); track item.path) {
            <a [routerLink]="item.path" (click)="closeMore($event)"><app-icon [name]="item.icon" />{{ item.label }}</a>
          }
          <button type="button" (click)="theme.cycle()"><app-icon name="auto" />Tema: {{ themeLabel() }}</button>
          <button type="button" (click)="session.logout()"><app-icon name="logout" />Cerrar sesión</button>
        </div>
      </details>
    </nav>`,
})
export class Shell {
  readonly session = inject(Session);
  readonly theme = inject(Theme);
  private readonly router = inject(Router);
  readonly brand = BRAND;

  readonly menu = computed(() => MENU.filter(i =>
    (i.needsEmployee ? this.session.employeeLinked() : true) &&
    (i.roles ? this.session.hasAny(...i.roles) : true)));
  readonly primaryTabs = computed(() => this.menu().slice(0, 3));
  readonly overflow = computed(() => this.menu().slice(3));
  readonly roleText = computed(() => this.session.roles().map(r => ROLE_LABEL[r]).slice(0, 2).join(' · '));
  readonly themeLabel = computed(() => ({ auto: 'automático', light: 'claro', dark: 'oscuro' })[this.theme.choice()]);

  switchTenant(id: string): void {
    this.session.select(id);
    void this.router.navigateByUrl('/').then(() => window.location.reload());
  }

  closeMore(ev: Event): void {
    (ev.target as HTMLElement).closest('details')?.removeAttribute('open');
  }
}
