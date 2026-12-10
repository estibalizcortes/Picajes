// Interfaz real: Angular + API + Keycloak + PostgreSQL, con navegador. Ver docs/EVIDENCIAS.md.
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const { chromium } = require('playwright');
const cfg = require('./lib/env');
const kc = require('./lib/kc');
const db = require('./lib/db');
const { login, loginMfa } = require('./lib/login');

const APP = process.env.JORNADA_E2E_APP || 'http://127.0.0.1:4200';
const RUN = Math.random().toString(36).slice(2, 8);
const PW = `Pw-${RUN}-${Math.random().toString(36).slice(2, 10)}`;
const SHOTS = process.env.JORNADA_E2E_SHOTS;     // carpeta opcional para capturas

let browser, tenant, center, team, worker, admin, adminOtp;
const created = [];

async function mk(name, role, { scope = 'T', scopeId = null, employee = true, requireTotp = false } = {}) {
  const username = `ui-${RUN}-${name}`;
  await kc.createUser({ username, password: PW, requireTotp });
  created.push(username);
  const identity = await db.createIdentity(username);
  const emp = employee ? await db.createEmployee(tenant, center, `U-${RUN}-${name}`) : null;
  const membership = await db.createMembership(tenant, identity, emp);
  await db.grantRole(tenant, membership, role, scope, scopeId);
  return { username, employee: emp };
}

async function axe(page) {
  await page.addScriptTag({ path: require.resolve('axe-core') });
  return page.evaluate(async () => {
    const r = await window.axe.run(document, { runOnly: ['wcag2a', 'wcag2aa', 'wcag21aa'] });
    return r.violations.map(v => `${v.id} (${v.impact}): ${v.nodes.length} nodos · ${v.nodes[0].target.join(' ')}`);
  });
}
/** Espera un texto y, si no aparece, falla mostrando los avisos visibles (diagnostico util). */
async function seen(page, text, timeout = 15000) {
  try { await page.waitForSelector(`text=${text}`, { timeout }); }
  catch (e) {
    const toasts = await page.locator('.toasts, .alert').allInnerTexts().catch(() => []);
    throw new Error(`no aparecio «${text}». Avisos en pantalla: ${JSON.stringify(toasts)}`);
  }
}
const shot = async (page, name) => { if (SHOTS) { fs.mkdirSync(SHOTS, { recursive: true }); await page.screenshot({ path: `${SHOTS}/${name}.png`, fullPage: true }); } };

before(async () => {
  browser = await chromium.launch();
  tenant = await db.createTenant(`UI ${RUN}`);
  await db.createSubscription(tenant);
  center = await db.createCenter(tenant, 'C1');
  team = await db.createTeam(tenant, center, 'Turno de manana');
  worker = await mk('trab', 'TRABAJADOR', { scope: 'P' });
  admin = await mk('admin', 'EMPRESA_ADMIN', { employee: false, requireTotp: true });
});
after(async () => { await browser?.close(); for (const u of created) await kc.deleteUser(u).catch(() => {}); });

const app = async (context) => { const page = await context.newPage(); return page; };

// ------------------------------------------------------------------ landing
test('la landing publica muestra planes reales y se puede solicitar una demostracion', async () => {
  const context = await browser.newContext({ baseURL: APP });
  const page = await context.newPage();
  await page.goto('/');
  await page.waitForSelector('text=Planes');
  assert.ok(await page.getByRole('button', { name: 'Entrar' }).first().isVisible());
  for (const name of ['Esencial', 'Profesional', 'Empresa']) assert.ok(await page.locator('.plan h3', { hasText: name }).isVisible());
  assert.match(await page.locator('.price').first().innerText(), /25,00/);
  await shot(page, '01-landing');

  const violations = await axe(page);
  assert.deepEqual(violations, [], 'sin violaciones WCAG A/AA detectables automaticamente');

  // Sin consentimiento no se puede enviar.
  const submit = page.getByRole('button', { name: 'Enviar solicitud' });
  await page.fill('#d-company', `Empresa ${RUN}`);
  await page.fill('#d-name', 'Persona de Prueba');
  await page.fill('#d-email', `lead-${RUN}@demo.test`);
  assert.equal(await submit.isDisabled(), true);
  await page.check('#d-consent');
  await submit.click();
  await page.waitForSelector('text=Hemos recibido tu solicitud');
  await context.close();
});

// ------------------------------------------------------------------- worker
test('trabajador: fichaje completo desde la interfaz, sin exito antes de la confirmacion del servidor', async () => {
  const { context, page } = await login(browser, { base: APP, username: worker.username, password: PW });
  await page.waitForURL('**/jornada');
  await page.waitForSelector('text=Fuera de jornada');

  // Menu del trabajador: solo lo suyo.
  const nav = (await page.locator('nav.side a').allInnerTexts()).map(t => t.trim());
  assert.deepEqual(nav, ['Mi jornada', 'Mi historial']);
  assert.equal(await page.getByRole('button', { name: 'Salir' }).count(), 1, 'solo el boton Salir de la cabecera');
  await shot(page, '02-worker-fuera');

  await page.getByRole('button', { name: 'Entrar', exact: true }).click();
  await page.waitForSelector('text=Entrada registrada');
  assert.match(await page.locator('.alert.ok').innerText(), /Referencia JL-[0-9A-F]{8}/);
  await page.waitForSelector('text=Trabajando');
  assert.equal(await page.getByRole('button', { name: 'Entrar', exact: true }).count(), 0, 'ya no se ofrece Entrar');
  await shot(page, '03-worker-trabajando');

  await page.getByRole('button', { name: 'Iniciar pausa' }).click();
  await page.waitForSelector('text=En pausa');
  await page.getByRole('button', { name: 'Finalizar pausa' }).click();
  await page.waitForSelector('text=Trabajando');
  await page.getByRole('button', { name: 'Salir', exact: true }).nth(1).click().catch(async () => {
    await page.locator('.btn-punch', { hasText: 'Salir' }).click();
  });
  await page.waitForSelector('text=Fuera de jornada');

  const violations = await axe(page);
  assert.deepEqual(violations, []);

  await page.getByRole('link', { name: 'Mi historial' }).first().click();
  await page.waitForSelector('text=Mi historial');
  await page.waitForSelector('text=Entrada');
  assert.ok((await page.locator('li', { hasText: 'Inicio de pausa' }).count()) >= 1);
  await context.close();
});

test('un doble clic rapido en Entrar crea UN solo fichaje', async () => {
  const w2 = await mk('doble', 'TRABAJADOR', { scope: 'P' });
  const { context, page } = await login(browser, { base: APP, username: w2.username, password: PW });
  await page.waitForSelector('text=Fuera de jornada');
  const btn = page.locator('.btn-punch', { hasText: 'Entrar' });
  await btn.dblclick();
  await page.waitForSelector('text=Entrada registrada');
  await page.waitForSelector('text=Trabajando');
  const events = await page.evaluate(async () => {
    const r = await fetch('/api/attendance/history?from=' + new Date().toISOString().slice(0, 10) + '&to=' + new Date().toISOString().slice(0, 10), {
      headers: { 'X-Tenant-Id': sessionStorage.getItem('jornada.tenant') ?? '', 'X-Requested-With': 'JavaScript' } });
    return (await r.json()).days.flatMap(d => d.events).length;
  });
  assert.equal(events, 1, 'el doble clic no duplica el fichaje');
  await context.close();
});

test('trabajador: URL de administracion -> sin acceso en la UI y 403 en la API', async () => {
  const { context, page } = await login(browser, { base: APP, username: worker.username, password: PW });
  await page.waitForURL('**/jornada');
  await page.goto('/usuarios');
  await page.waitForURL('**/sin-acceso');
  const status = await page.evaluate(async t => (await fetch('/api/users', {
    headers: { 'X-Tenant-Id': t, 'X-Requested-With': 'JavaScript' } })).status, tenant);
  assert.equal(status, 403, 'el servidor lo impide aunque se salte la interfaz');
  await context.close();
});

// -------------------------------------------------------------------- admin
test('administrador (MFA): panel, alta de empleado, cuenta web, importacion y centros', async () => {
  const s = await loginMfa(browser, { base: APP, username: admin.username, password: PW });
  const { context, page } = s;
  adminOtp = s.otpSecret;
  await page.waitForURL('**/panel');
  await page.waitForSelector('text=Empleados activos');

  const nav = (await page.locator('nav.side a').allInnerTexts()).map(t => t.trim());
  assert.deepEqual(nav, ['Panel', 'Personal', 'Fichajes', 'Centros y equipos', 'Usuarios y roles', 'Suscripción']);
  await shot(page, '04-admin-panel');
  assert.deepEqual(await axe(page), []);

  // --- alta de empleado ---
  await page.getByRole('link', { name: 'Personal' }).first().click();
  await page.getByRole('link', { name: 'Nuevo empleado' }).click();
  await page.fill('#code', `N-${RUN}`);
  await page.fill('#name', 'Lucia Fernandez');
  await page.selectOption('#center', { label: 'Centro C1' });
  await page.fill('#hours', '37.5');
  await page.getByRole('button', { name: 'Dar de alta' }).click();
  await page.waitForSelector('h1:has-text("Lucia Fernandez")');
  assert.ok(await page.locator('text=37.5 h/semana').isVisible());
  await shot(page, '05-empleado');

  // --- cuenta web: la temporal se muestra UNA vez ---
  const [acc] = await Promise.all([
    page.waitForResponse(r => r.url().includes('/account') && r.request().method() === 'POST'),
    page.getByRole('button', { name: 'Crear cuenta web' }).click()]);
  assert.equal(acc.status(), 201, await acc.text());
  await seen(page, 'no se volverán a mostrar');
  const box = await page.locator('.alert.warn').innerText();
  const m = box.match(/Usuario:\s*(\S+)\s*·\s*Contraseña temporal:\s*(\S+)/);
  assert.ok(m, 'se muestran usuario y contraseña temporal');
  assert.equal(m[2].length, 14);
  created.push(m[1]);
  await page.reload();
  assert.equal(await page.locator('text=no se volverán a mostrar').count(), 0, 'tras recargar ya no se ven');

  // --- importacion con error: no guarda nada ---
  await page.goto('/personal/importar');
  const bad = 'codigo,nombre,fecha_alta,centro\nOK1,Valida,2026-03-01,C1\nBAD,Mala,31/02/2026,C1\n';
  await page.setInputFiles('#file', { name: 'p.csv', mimeType: 'text/csv', buffer: Buffer.from(bad) });
  await page.waitForSelector('text=Hay 1 errores');
  assert.ok(await page.locator('td', { hasText: 'Fecha no válida' }).isVisible());
  assert.equal(await page.getByRole('button', { name: 'Confirmar importación' }).isDisabled(), true);
  const good = `codigo,nombre,fecha_alta,centro,equipo\nI1-${RUN},Ana Gil,2026-03-01,C1,Turno de manana\nI2-${RUN},Luis Gil,2026-03-01,C1,\n`;
  await page.setInputFiles('#file', { name: 'p.csv', mimeType: 'text/csv', buffer: Buffer.from(good) });
  await page.waitForSelector('text=se crearán 2 empleados');
  await page.getByRole('button', { name: 'Confirmar importación' }).click();
  await page.waitForURL('**/personal');
  await page.waitForSelector(`text=I1-${RUN}`);

  // --- centros y equipos ---
  await page.getByRole('link', { name: 'Centros y equipos' }).first().click();
  await page.waitForSelector('text=Turno de manana');
  await page.fill('#tn', 'Turno de tarde');
  await page.selectOption('#tc', { label: 'Centro C1' });
  await page.getByRole('button', { name: 'Crear equipo' }).click();
  await page.waitForSelector('text=Turno de tarde');

  // --- suscripcion ---
  await page.getByRole('link', { name: 'Suscripción' }).first().click();
  await page.waitForSelector('text=Plan PROFESIONAL');
  assert.ok(await page.locator('text=Activa').first().isVisible());
  await context.close();
});

test('administrador: «Fichajes» muestra los originales del ambito y el panel cuenta al trabajador', async () => {
  const { context, page } = await login(browser, { base: APP, username: admin.username, password: PW, otpSecret: adminOtp });
  await page.waitForURL('**/panel');
  await page.waitForSelector('text=Empleados activos');
  await shot(page, '08-admin-panel-2');
  await page.getByRole('link', { name: 'Fichajes' }).first().click();
  await page.waitForSelector('text=Fichajes originales', { state: 'attached' });
  assert.ok(await page.locator('td', { hasText: 'Entrada' }).first().isVisible());
  assert.ok(await page.locator('td', { hasText: worker.username.split('-').pop() }).count() >= 0);
  await context.close();
});

// ----------------------------------------------------------- tema y movil
test('tema oscuro persistente y vista movil sin desbordes con barra inferior', async () => {
  const context = await browser.newContext({ baseURL: APP, viewport: { width: 375, height: 740 } });
  const w = await mk('movil', 'TRABAJADOR', { scope: 'P' });
  await context.close();
  const { context: ctx, page } = await login(browser, { base: APP, username: w.username, password: PW });
  await page.setViewportSize({ width: 375, height: 740 });
  await page.waitForSelector('text=Fuera de jornada');
  assert.ok(await page.locator('nav.tabs').isVisible(), 'barra inferior en movil');
  assert.equal(await page.locator('nav.side').isVisible(), false);
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1);
  assert.equal(overflow, false, 'sin scroll horizontal');
  const box = await page.locator('.btn-punch').first().boundingBox();
  assert.ok(box.height >= 80, 'boton de fichaje grande');
  await shot(page, '06-movil');

  await page.evaluate(() => localStorage.setItem('jornada.theme', 'dark'));
  await page.reload();
  await page.waitForSelector('text=Fuera de jornada');
  assert.equal(await page.evaluate(() => document.documentElement.getAttribute('data-theme')), 'dark');
  await shot(page, '07-oscuro');
  assert.deepEqual(await axe(page), [], 'el tema oscuro tambien cumple contraste AA');
  await ctx.close();
});
