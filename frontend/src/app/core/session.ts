import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from './api';
import { Membership, Role, SessionDto } from './models';

const TENANT_KEY = 'jornada.tenant';

/** Estado de sesion de la interfaz. Es informacion para dibujar la pantalla, no control de acceso. */
@Injectable({ providedIn: 'root' })
export class Session {
  private readonly api = inject(Api);
  private readonly router = inject(Router);

  readonly dto = signal<SessionDto | null>(null);          // null = aun cargando
  readonly activeTenantId = signal<string | null>(null);

  readonly loaded = computed(() => this.dto() !== null);
  readonly authenticated = computed(() => this.dto()?.authenticated === true);
  readonly username = computed(() => this.dto()?.username ?? '');
  readonly mfa = computed(() => this.dto()?.mfa === true);
  readonly csrf = computed(() => this.dto()?.csrfToken ?? null);
  readonly memberships = computed<Membership[]>(() => this.dto()?.memberships ?? []);
  readonly active = computed(() => this.memberships().find(m => m.tenantId === this.activeTenantId()) ?? null);
  readonly roles = computed<Role[]>(() => this.active()?.roles ?? []);
  readonly employeeLinked = computed(() => this.active()?.employeeLinked === true);

  hasAny(...wanted: Role[]): boolean {
    const mine = this.roles();
    return wanted.some(r => mine.includes(r));
  }

  async load(): Promise<void> {
    try {
      const dto = await this.api.get<SessionDto>('/session');
      this.dto.set(dto);
      this.chooseTenant(dto);
    } catch {
      this.dto.set({ authenticated: false, username: null, mfa: false, csrfToken: null, memberships: [] });
    }
  }

  private chooseTenant(dto: SessionDto): void {
    const saved = this.read();
    const valid = dto.memberships.find(m => m.tenantId === saved);
    if (valid) this.activeTenantId.set(valid.tenantId);
    else if (dto.memberships.length === 1) this.select(dto.memberships[0].tenantId);
    else this.activeTenantId.set(null);
  }

  select(tenantId: string): void {
    this.activeTenantId.set(tenantId);
    try { sessionStorage.setItem(TENANT_KEY, tenantId); } catch { /* almacenamiento no disponible: solo conveniencia */ }
  }

  private read(): string | null {
    try { return sessionStorage.getItem(TENANT_KEY); } catch { return null; }
  }

  login(): void {
    window.location.href = '/api/auth/login';
  }

  async logout(): Promise<void> {
    try {
      const out = await this.api.post<{ logoutUrl: string }>('/auth/logout');
      try { sessionStorage.removeItem(TENANT_KEY); } catch { /* sin almacenamiento */ }
      window.location.href = out.logoutUrl;     // cierra tambien la sesion unica del proveedor
    } catch {
      window.location.href = '/';
    }
  }

  /** La sesion del servidor ya no es valida (caducada o revocada). */
  expired(): void {
    this.dto.set({ authenticated: false, username: null, mfa: false, csrfToken: null, memberships: [] });
    void this.router.navigateByUrl('/');
  }
}
