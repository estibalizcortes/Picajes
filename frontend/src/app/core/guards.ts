import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Session } from './session';
import { Role } from './models';

/** Exige sesion iniciada y empresa elegida. El servidor vuelve a comprobarlo todo. */
export const authGuard: CanActivateFn = (_route, state) => {
  const s = inject(Session);
  const router = inject(Router);
  if (!s.authenticated()) return router.parseUrl('/');
  if (!s.active() && s.memberships().length > 1 && !state.url.startsWith('/seleccionar-empresa')) {
    return router.parseUrl('/seleccionar-empresa');
  }
  if (!s.active() && s.memberships().length === 0) return router.parseUrl('/sin-acceso');
  return true;
};

export const rolesGuard = (...roles: Role[]): CanActivateFn => () => {
  const s = inject(Session);
  return s.hasAny(...roles) ? true : inject(Router).parseUrl('/sin-acceso');
};

export const employeeGuard: CanActivateFn = () => {
  const s = inject(Session);
  return s.employeeLinked() ? true : inject(Router).parseUrl('/sin-acceso');
};
