import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { apiInterceptor } from './core/interceptor';
import { Session } from './core/session';
import { Theme } from './core/theme';
import { routes } from './app.routes';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    provideHttpClient(withInterceptors([apiInterceptor])),
    // La sesion se conoce ANTES de pintar nada: asi no hay parpadeos de pantalla privada.
    provideAppInitializer(() => { inject(Theme); return inject(Session).load(); }),
  ],
};
