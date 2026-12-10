import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { Center, EmployeeSummary, Page } from '../../core/models';
import { Session } from '../../core/session';
import { messageOf } from '../../core/toast';
import { Icon } from '../../ui/icon';
import { PageHeader } from '../../ui/page-header';
import { Pager } from '../../ui/pager';
import { State } from '../../ui/state';

@Component({
  selector: 'app-employees',
  imports: [FormsModule, RouterLink, State, PageHeader, Pager, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Personal" subtitle="Solo ves a las personas de tu ámbito.">
      @if (canManage()) {
        <a class="btn" routerLink="/personal/importar"><app-icon name="upload" [size]="18" /> Importar CSV</a>
        <a class="btn primary" routerLink="/personal/nuevo"><app-icon name="plus" [size]="18" /> Nuevo empleado</a>
      }
    </app-page-header>
    <form class="card row" style="margin-bottom:1rem" (ngSubmit)="search()" role="search">
      <div class="field" style="margin:0;flex:2;min-width:200px"><label for="q">Buscar por nombre o código</label>
        <input id="q" name="q" [(ngModel)]="q" autocomplete="off"></div>
      <div class="field" style="margin:0;flex:1;min-width:150px"><label for="st">Estado</label>
        <select id="st" name="st" [(ngModel)]="status" (change)="search()">
          <option value="">Todos</option><option value="ACTIVO">Activos</option><option value="BAJA">De baja</option></select></div>
      <div class="field" style="margin:0;flex:1;min-width:150px"><label for="ce">Centro</label>
        <select id="ce" name="ce" [(ngModel)]="centerId" (change)="search()">
          <option value="">Todos</option>@for (c of centers(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
      <button type="submit" class="btn primary" style="align-self:flex-end"><app-icon name="search" [size]="18" /> Buscar</button>
    </form>
    <app-state [loading]="loading()" [error]="error()" [empty]="data()?.total === 0" emptyText="No hay personas con esos filtros.">
      @if (data(); as p) {
        <div class="table-wrap">
          <table class="table">
            <caption class="sr-only">Listado de personal</caption>
            <thead><tr><th scope="col">Código</th><th scope="col">Nombre</th><th scope="col">Estado</th><th scope="col">Centro</th><th scope="col">Equipo</th><th scope="col">Cuenta</th></tr></thead>
            <tbody>
              @for (e of p.items; track e.id) {
                <tr>
                  <td class="mono">{{ e.code }}</td>
                  <td><a [routerLink]="['/personal', e.id]">{{ e.displayName }}</a></td>
                  <td><span class="badge" [class.ok]="e.status === 'ACTIVO'" [class.warn]="e.status !== 'ACTIVO'">{{ e.status === 'ACTIVO' ? 'Activo' : 'De baja' }}</span></td>
                  <td>{{ e.centerName ?? '—' }}</td><td>{{ e.teamName ?? '—' }}</td>
                  <td>@if (e.hasAccount) { <span class="badge info">Con cuenta</span> } @else { <span class="muted small">Solo quiosco</span> }</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <div style="margin-top:.75rem"><app-pager [page]="p.page" [size]="p.size" [total]="p.total" (go)="goto($event)" /></div>
      }
    </app-state>`,
})
export class Employees {
  private readonly api = inject(Api);
  private readonly session = inject(Session);
  readonly data = signal<Page<EmployeeSummary> | null>(null);
  readonly centers = signal<Center[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  q = ''; status = ''; centerId = '';
  private page = 0;

  readonly canManage = () => this.session.hasAny('EMPRESA_ADMIN', 'RRHH');

  constructor() {
    this.api.get<Center[]>('/centers').then(c => this.centers.set(c)).catch(() => this.centers.set([]));
    void this.load();
  }

  search(): void { this.page = 0; void this.load(); }
  goto(p: number): void { this.page = p; void this.load(); }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.data.set(await this.api.get<Page<EmployeeSummary>>('/employees',
        { q: this.q, status: this.status, centerId: this.centerId, page: this.page, size: 25 }));
      this.error.set(null);
    } catch (e) {
      this.error.set(messageOf(e, 'No se ha podido cargar el personal.'));
    } finally {
      this.loading.set(false);
    }
  }
}
