import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { ImportPreview } from '../../core/models';
import { Toasts } from '../../core/toast';
import { Icon } from '../../ui/icon';
import { PageHeader } from '../../ui/page-header';

const ERROR_TEXT: Record<string, string> = {
  CODIGO_INVALIDO: 'Código no válido (letras, números, punto, guion; máx. 32).',
  CODIGO_REPETIDO_EN_FICHERO: 'El código está repetido en el fichero.',
  CODIGO_EXISTE: 'Ya existe un empleado con ese código.',
  NOMBRE_INVALIDO: 'Falta el nombre o es demasiado largo.',
  FECHA_INVALIDA: 'Fecha no válida (usa AAAA-MM-DD o DD/MM/AAAA).',
  CENTRO_DESCONOCIDO: 'El centro no existe.',
  CENTRO_ARCHIVADO: 'El centro está archivado.',
  CENTRO_FUERA_DE_AMBITO: 'No puedes dar de alta personal en ese centro.',
  EQUIPO_DESCONOCIDO: 'El equipo no existe en ese centro.',
  HORAS_INVALIDAS: 'Horas no válidas (0 a 168, con coma o punto).',
  MODALIDAD_INVALIDA: 'Modalidad no válida (PRESENCIAL, TELETRABAJO o MIXTA).',
};

@Component({
  selector: 'app-employee-import',
  imports: [RouterLink, PageHeader, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page-header title="Importar personal" subtitle="Se guarda todo o nada: una fila con error, o superar tu cupo, cancela la importación." />
    <div class="stack" style="max-width:860px">
      <div class="card">
        <ol>
          <li><button type="button" class="btn small" (click)="template()"><app-icon name="download" [size]="16" /> Descargar plantilla</button></li>
          <li>Rellénala (códigos de centro y de equipo tal como los ves en «Centros y equipos») y guárdala como CSV.</li>
          <li>Súbela aquí y revisa la vista previa antes de confirmar.</li>
        </ol>
        <div class="field"><label for="file">Fichero CSV (UTF-8, máx. 2.000 filas)</label>
          <input id="file" type="file" accept=".csv,text/csv,text/plain" (change)="pick($event)"></div>
        <p class="muted small">Los errores se indican por fila y campo sin mostrar el contenido de la celda.</p>
      </div>

      @if (preview(); as p) {
        <div class="card">
          <h2>Vista previa</h2>
          <p><strong>{{ p.rows }}</strong> filas · empleados activos: <strong>{{ p.activeEmployees }}</strong> de <strong>{{ p.maxActiveEmployees }}</strong> permitidos.</p>
          @if (p.exceedsQuota) { <div class="alert danger" role="alert">Con esta importación superarías el cupo de tu plan. No se puede guardar.</div> }
          @if (p.errors.length > 0) {
            <div class="alert danger" role="alert">Hay {{ p.errors.length }} errores. Corrige el fichero y vuelve a subirlo.</div>
            <div class="table-wrap" style="margin-top:.75rem"><table class="table">
              <thead><tr><th scope="col">Fila</th><th scope="col">Campo</th><th scope="col">Problema</th></tr></thead>
              <tbody>@for (e of p.errors; track $index) { <tr><td class="mono">{{ e.row }}</td><td>{{ e.field }}</td><td>{{ text(e.code) }}</td></tr> }</tbody>
            </table></div>
          } @else if (!p.exceedsQuota) {
            <div class="alert ok" role="status">Todo correcto: se crearán {{ p.rows }} empleados.</div>
          }
          <div class="row" style="margin-top:1rem">
            <button type="button" class="btn primary" [disabled]="!p.valid || busy()" (click)="confirm()">Confirmar importación</button>
            <a class="btn" routerLink="/personal">Cancelar</a>
          </div>
        </div>
      }
    </div>`,
})
export class EmployeeImport {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly toasts = inject(Toasts);
  readonly preview = signal<ImportPreview | null>(null);
  readonly busy = signal(false);
  private csv = '';

  text(code: string): string { return ERROR_TEXT[code] ?? code; }

  template(): void {
    const body = 'codigo,nombre,fecha_alta,centro,equipo,horas_semana,modalidad\n'
      + 'E001,Nombre Apellidos,2026-01-15,C1,,40,PRESENCIAL\n';
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob(['﻿' + body], { type: 'text/csv' }));
    a.download = 'plantilla-personal.csv';
    a.click();
    URL.revokeObjectURL(a.href);
  }

  async pick(ev: Event): Promise<void> {
    const file = (ev.target as HTMLInputElement).files?.[0];
    this.preview.set(null);
    if (!file) return;
    this.csv = await file.text();
    this.busy.set(true);
    try {
      this.preview.set(await this.api.postCsv<ImportPreview>('/employees/import/preview', this.csv));
    } catch (e) {
      this.toasts.error(e);
    } finally {
      this.busy.set(false);
    }
  }

  async confirm(): Promise<void> {
    this.busy.set(true);
    try {
      const r = await this.api.postCsv<{ created: number }>('/employees/import', this.csv);
      this.toasts.ok(`Importación completada: ${r.created} empleados.`);
      void this.router.navigateByUrl('/personal');
    } catch (e) {
      this.toasts.error(e);
    } finally {
      this.busy.set(false);
    }
  }
}
