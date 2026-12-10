import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { Session } from './session';

const NO_TENANT = ['/api/session', '/api/public/', '/api/auth/'];

/**
 * Anade lo que el servidor exige a cada peticion: cabecera que evita la redireccion
 * del flujo OIDC, token CSRF firmado en las mutaciones y la empresa activa. El tenant
 * es una PETICION que el servidor valida contra la base de datos; no una verdad.
 */
export const apiInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith('/api/')) return next(req);
  const session = inject(Session);
  const router = inject(Router);

  let headers = req.headers.set('X-Requested-With', 'JavaScript');
  if (req.method !== 'GET' && req.method !== 'HEAD' && session.csrf()) {
    headers = headers.set('X-XSRF-TOKEN', session.csrf()!);
  }
  const tenant = session.activeTenantId();
  if (tenant && !NO_TENANT.some(p => req.url.startsWith(p))) {
    headers = headers.set('X-Tenant-Id', tenant);
  }
  return next(req.clone({ headers })).pipe(
    catchError((err: unknown) => {
      if (err instanceof HttpErrorResponse) {
        const code = (err.error as { code?: string } | null)?.code;
        if ((err.status === 401 || err.status === 499) && req.url !== '/api/session') {
          session.expired();
        } else if (err.status === 403 && code === 'MFA_REQUERIDO') {
          void router.navigateByUrl('/mfa');
        }
      }
      return throwError(() => err);
    }),
  );
};
