import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { BRAND } from '../brand';
import { homeFor } from '../core/menu';
import { Session } from '../core/session';

@Component({
  selector: 'app-mfa-required',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="card" style="max-width:640px;margin:8vh auto;padding:2rem" id="contenido">
      <h1>Verificación en dos pasos requerida</h1>
      <p>Tu perfil gestiona datos laborales de otras personas, así que {{ brand.name }} exige un segundo factor (código TOTP de una app autenticadora).</p>
      @if (!session.mfa()) {
        <div class="alert warn" role="status">Esta sesión no ha usado el segundo factor.</div>
      }
      <ol>
        <li>Si todavía no lo has activado, en el siguiente inicio de sesión se te pedirá configurarlo.</li>
        <li>Si ya lo tienes, cierra la sesión y vuelve a entrar: se te pedirá el código.</li>
      </ol>
      <div class="row">
        <button type="button" class="btn primary" (click)="session.logout()">Cerrar sesión y volver a entrar</button>
        <a class="btn" routerLink="/">Inicio</a>
      </div>
      <p class="muted small" style="margin-top:1rem">Las personas que solo fichan como trabajadores no necesitan este paso.</p>
    </main>`,
})
export class MfaRequired {
  readonly session = inject(Session);
  readonly brand = BRAND;
}

@Component({
  selector: 'app-no-access',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="card" style="max-width:560px;margin:8vh auto;padding:2rem" id="contenido">
      <h1>No tienes acceso a esta sección</h1>
      <p>Tu perfil no incluye esta pantalla. Si crees que es un error, habla con la administración de tu empresa.</p>
      <div class="row">
        <a class="btn primary" [routerLink]="home()">Ir a mi inicio</a>
        <button type="button" class="btn" (click)="session.logout()">Cerrar sesión</button>
      </div>
    </main>`,
})
export class NoAccess {
  readonly session = inject(Session);
  home(): string { return this.session.authenticated() ? homeFor(this.session.roles(), this.session.employeeLinked()) : '/'; }
}

@Component({
  selector: 'app-tenant-select',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="card" style="max-width:560px;margin:8vh auto;padding:2rem" id="contenido">
      <h1>¿En qué empresa quieres trabajar?</h1>
      <p class="muted">Solo se muestran las empresas a las que tienes acceso. Trabajas con una cada vez.</p>
      <div class="stack">
        @for (m of session.memberships(); track m.tenantId) {
          <button type="button" class="btn block" (click)="choose(m.tenantId)">{{ m.name }}</button>
        }
      </div>
    </main>`,
})
export class TenantSelect {
  readonly session = inject(Session);
  private readonly router = inject(Router);
  choose(id: string): void {
    this.session.select(id);
    void this.router.navigateByUrl(homeFor(this.session.roles(), this.session.employeeLinked()));
  }
}

@Component({
  selector: 'app-not-found',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<main class="card center" style="max-width:520px;margin:10vh auto;padding:2rem" id="contenido">
    <h1>Página no encontrada</h1><p class="muted">La dirección no existe o ha cambiado.</p>
    <a class="btn primary" routerLink="/">Volver al inicio</a></main>`,
})
export class NotFound {}
