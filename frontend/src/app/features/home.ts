import { ChangeDetectionStrategy, Component, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { Api } from '../core/api';
import { BRAND } from '../brand';
import { euros } from '../core/format';
import { homeFor } from '../core/menu';
import { PlanView } from '../core/models';
import { Session } from '../core/session';
import { Theme } from '../core/theme';
import { Toasts, messageOf } from '../core/toast';
import { Icon } from '../ui/icon';

const FEATURE_LABEL: Record<string, string> = {
  FICHAJE: 'Fichaje web y en quiosco', HISTORIAL: 'Historial y correcciones', CORRECCIONES: 'Correcciones con revisión',
  EXPORT_LEGAL: 'Exportación de registros', QUIOSCO: 'Quiosco para tablet compartida', TURNOS: 'Turnos y cuadrantes',
  VACACIONES: 'Vacaciones y permisos', BOLSA: 'Bolsa de horas', INFORMES_AVANZADOS: 'Informes avanzados',
  ROLES_PERSONALIZADOS: 'Roles personalizados', MULTICENTRO_AVANZADO: 'Multicentro avanzado', INFORMES_AGREGADOS: 'Informes agregados',
};

/** Pagina de inicio: landing privada si no hay sesion, redireccion al inicio del perfil si la hay. */
@Component({
  selector: 'app-home',
  imports: [ReactiveFormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: [`
    .top { display:flex; align-items:center; gap:.75rem; padding:.75rem 1.25rem; border-bottom:1px solid var(--border); background:var(--surface); }
    .brand { display:flex; align-items:center; gap:.6rem; font-weight:800; font-size:1.15rem; }
    .logo { width:34px; height:34px; border-radius:10px; background:var(--primary); color:var(--on-primary); display:grid; place-items:center; }
    .hero { padding: clamp(2.5rem, 8vw, 5.5rem) 1.25rem; text-align:center; background: linear-gradient(180deg, var(--primary-soft), var(--bg)); }
    .hero h1 { font-size: clamp(2rem, 5.5vw, 3.4rem); max-width: 20ch; margin: 0 auto 1rem; }
    .hero p { max-width: 60ch; margin: 0 auto 1.5rem; font-size: 1.15rem; color: var(--muted); }
    section.block { padding: 2.5rem 1.25rem; max-width: 1100px; margin: 0 auto; }
    .plan.featured { border-color: var(--primary); border-width: 2px; }
    .price { font-size: 2rem; font-weight: 800; }
    ul.ticks { list-style: none; padding: 0; margin: .75rem 0 0; display: flex; flex-direction: column; gap: .35rem; }
    ul.ticks li::before { content: '✓ '; color: var(--success); font-weight: 800; }
    details { border-bottom: 1px solid var(--border); padding: .8rem 0; } summary { font-weight: 700; cursor: pointer; }
    footer { padding: 2rem 1.25rem; text-align:center; color: var(--muted); border-top:1px solid var(--border); }
  `],
  template: `
    @if (!session.authenticated()) {
      <a class="skip-link" href="#contenido">Saltar al contenido</a>
      <header class="top">
        <span class="brand"><span class="logo"><app-icon name="clock" [size]="18" /></span>{{ brand.name }}</span>
        <span class="spacer" style="flex:1"></span>
        <button type="button" class="btn ghost small" (click)="theme.cycle()"><app-icon name="auto" /><span class="sr-only">Cambiar tema</span></button>
        <a class="btn small" href="#demo">Solicitar demostración</a>
        <button type="button" class="btn primary small" (click)="session.login()">Entrar</button>
      </header>

      <main id="contenido">
        <div class="hero">
          <h1>Control horario sin complicaciones para tu empresa</h1>
          <p>Tus trabajadores fichan en una tablet común o desde el móvil. Tú ves quién está trabajando, corriges errores con
            trazabilidad y tienes los registros listos para cuando los necesites. Sin vigilancia: sin GPS continuo, sin fotos, sin biometría.</p>
          <div class="row" style="justify-content:center">
            <a class="btn primary" href="#demo">Solicitar una demostración</a>
            <button type="button" class="btn" (click)="session.login()">Ya tengo cuenta</button>
          </div>
        </div>

        <section class="block" aria-labelledby="casos">
          <h2 id="casos">Pensado para quien no tiene un departamento de informática</h2>
          <div class="grid cols-3">
            <div class="card"><h3>Fábricas y almacenes</h3><p class="muted">Entradas simultáneas en dos turnos con una tablet común. Botones grandes, código y PIN de 6 dígitos.</p></div>
            <div class="card"><h3>Comercio y hostelería</h3><p class="muted">Turnos partidos y nocturnos, salidas pasada la medianoche y varios centros.</p></div>
            <div class="card"><h3>Campo y servicios</h3><p class="muted">Altas masivas por fichero, cuadrillas y trabajadores sin móvil ni correo.</p></div>
            <div class="card"><h3>Oficina y teletrabajo</h3><p class="muted">Fichaje desde el móvil o el ordenador, horarios flexibles y calendario.</p></div>
            <div class="card"><h3>Gestorías</h3><p class="muted">Acceso acotado, con periodo y centros, a los informes de sus clientes.</p></div>
            <div class="card"><h3>Microempresas</h3><p class="muted">Un administrador y los trabajadores: sin burocracia añadida.</p></div>
          </div>
        </section>

        <section class="block" aria-labelledby="privacidad">
          <h2 id="privacidad">Lo que NO hacemos</h2>
          <div class="card"><ul class="ticks">
            <li>No localizamos a tu plantilla: sin GPS continuo.</li><li>No guardamos fotos, huellas ni reconocimiento facial.</li>
            <li>No puntuamos la productividad ni espiamos pantallas o teclado.</li><li>No pedimos DNI, IBAN ni datos médicos.</li>
            <li>El registro original no se puede editar: las correcciones quedan aparte, con quién, cuándo y por qué.</li></ul></div>
        </section>

        <section class="block" aria-labelledby="planes">
          <h2 id="planes">Planes</h2>
          <p class="muted">Precios orientativos por mes, sin IVA. La plantilla no paga: contrata la empresa.</p>
          @if (plans().length === 0) { <p class="muted" role="status">Cargando planes…</p> }
          <div class="grid cols-3">
            @for (p of plans(); track p.code; let i = $index) {
              <div class="card plan" [class.featured]="i === 1">
                <h3>{{ p.name }}</h3>
                <div class="price">{{ euros(p.priceCents) }}<span class="muted small"> /mes</span></div>
                <p class="muted small">Hasta {{ p.maxEmployees }} empleados activos · {{ p.maxCenters }} {{ p.maxCenters === 1 ? 'centro' : 'centros' }}
                  · {{ p.maxTerminalsPerCenter }} {{ p.maxTerminalsPerCenter === 1 ? 'terminal' : 'terminales' }} por centro</p>
                <ul class="ticks">@for (f of p.features; track f) { <li>{{ featureLabel(f) }}</li> }</ul>
              </div>
            }
          </div>
        </section>

        <section class="block" aria-labelledby="faq">
          <h2 id="faq">Preguntas frecuentes</h2>
          <details><summary>¿Mis trabajadores necesitan móvil o correo?</summary><p>No. Pueden fichar en la tablet del centro con su código y un PIN. El correo es opcional.</p></details>
          <details><summary>¿Qué pasa si falla Internet?</summary><p>El quiosco no registra nada sin conexión y lo dice claramente en pantalla, para que nadie crea haber fichado sin haberlo hecho. Hay un procedimiento de contingencia manual.</p></details>
          <details><summary>¿Se pueden cambiar los fichajes?</summary><p>El registro original nunca se modifica. Una corrección es una solicitud que aprueba otra persona y queda auditada.</p></details>
          <details><summary>¿Es asesoramiento laboral o calcula nóminas?</summary><p>No. Ayuda a llevar el registro de jornada y a organizar el trabajo; no calcula salarios ni aplica sanciones.</p></details>
          <details><summary>¿Y si dejo de pagar?</summary><p>No perderás tus registros: seguirás pudiendo fichar y exportarlos. Solo se limitan las altas y funciones nuevas.</p></details>
        </section>

        <section class="block" id="demo" aria-labelledby="demo-t">
          <h2 id="demo-t">Solicitar una demostración</h2>
          @if (sent()) {
            <div class="alert ok" role="status">¡Gracias! Hemos recibido tu solicitud y te contactaremos.</div>
          } @else {
            <form class="card" [formGroup]="form" (ngSubmit)="send()" style="max-width:640px" novalidate>
              <div class="field"><label for="d-company">Empresa</label><input id="d-company" formControlName="company" autocomplete="organization" maxlength="160"></div>
              <div class="field"><label for="d-name">Tu nombre</label><input id="d-name" formControlName="contactName" autocomplete="name" maxlength="120"></div>
              <div class="field"><label for="d-email">Correo de contacto</label><input id="d-email" type="email" formControlName="email" autocomplete="email" maxlength="160"></div>
              <div class="field"><label for="d-notes">¿Qué necesitas? (opcional)</label>
                <textarea id="d-notes" formControlName="notes" maxlength="1000" placeholder="Número de personas, sector, si tenéis tablet…"></textarea>
                <span class="hint">No incluyas datos personales de tus empleados.</span></div>
              <div class="check"><input id="d-consent" type="checkbox" formControlName="consent">
                <label for="d-consent">Acepto que se use mi contacto únicamente para responder a esta solicitud. Puedes pedir que lo borremos en cualquier momento.</label></div>
              <button type="submit" class="btn primary" [disabled]="form.invalid || sending()">Enviar solicitud</button>
            </form>
          }
        </section>
      </main>
      <footer><p>{{ brand.name }} · Demostración privada. No sustituye el asesoramiento laboral ni jurídico.</p></footer>
    }`,
})
export class Home {
  readonly session = inject(Session);
  readonly theme = inject(Theme);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly toasts = inject(Toasts);
  private readonly fb = inject(FormBuilder);
  readonly brand = BRAND;
  readonly euros = euros;
  readonly plans = signal<PlanView[]>([]);
  readonly sent = signal(false);
  readonly sending = signal(false);

  readonly form = this.fb.nonNullable.group({
    company: ['', [Validators.required, Validators.maxLength(160)]],
    contactName: ['', [Validators.required, Validators.maxLength(120)]],
    email: ['', [Validators.required, Validators.email]],
    notes: [''],
    consent: [false, Validators.requiredTrue],
  });

  constructor() {
    effect(() => {
      if (this.session.authenticated()) {
        if (!this.session.active() && this.session.memberships().length > 1) void this.router.navigateByUrl('/seleccionar-empresa');
        else if (this.session.memberships().length === 0) void this.router.navigateByUrl('/sin-acceso');
        else void this.router.navigateByUrl(homeFor(this.session.roles(), this.session.employeeLinked()));
      }
    });
    if (!this.session.authenticated()) {
      this.api.get<PlanView[]>('/public/plans').then(p => this.plans.set(p)).catch(() => this.plans.set([]));
    }
  }

  featureLabel(f: string): string { return FEATURE_LABEL[f] ?? f; }

  async send(): Promise<void> {
    if (this.form.invalid) return;
    this.sending.set(true);
    try {
      await this.api.post('/public/demo-request', this.form.getRawValue());
      this.sent.set(true);
    } catch (e) {
      this.toasts.error(e, messageOf(e));
    } finally {
      this.sending.set(false);
    }
  }
}
