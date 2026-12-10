// Autenticacion de extremo a extremo: navegador real, Keycloak real, PostgreSQL real.
// Cubre AUTH-01..04, TEN-02 y el ciclo de sesion. Ver docs/EVIDENCIAS.md.
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const cfg = require('./lib/env');
const kc = require('./lib/kc');
const db = require('./lib/db');
const { login } = require('./lib/login');

const RUN = Math.random().toString(36).slice(2, 8);
const PW = `Pw-${RUN}-${Math.random().toString(36).slice(2, 10)}`;
const U = n => `e2e-${RUN}-${n}`;

let browser, tenant, otherTenant, center, ctxAdminMfa;
const users = {};
const created = [];

async function mkUser(name, { role, scope = 'T', scopeId = null, withEmployee = true, requireTotp = false }) {
  const username = U(name);
  await kc.createUser({ username, password: PW, requireTotp });
  created.push(username);
  const identity = await db.createIdentity(username);
  const employee = withEmployee ? await db.createEmployee(tenant, center, `E-${RUN}-${name}`) : null;
  const membership = await db.createMembership(tenant, identity, employee);
  const roleId = await db.grantRole(tenant, membership, role, scope, scopeId);
  users[name] = { username, identity, employee, membership, roleId };
  return users[name];
}

const csrfOf = async api => (await (await api.get('/api/session')).json()).csrfToken;
const punch = (api, u, action, key, headers = {}) => {
  const h = { 'X-Tenant-Id': tenant, ...headers };
  if (h['X-Tenant-Id'] === null) delete h['X-Tenant-Id'];   // null = omitir la cabecera
  return api.post('/api/attendance/events', {
    data: { employeeId: u.employee, centerId: center, action, idempotencyKey: key, source: 'WEB' },
    headers: h,
  });
};

before(async () => {
  browser = await chromium.launch();
  tenant = await db.createTenant(`E2E ${RUN}`);
  otherTenant = await db.createTenant(`E2E ${RUN} ajena`);
  center = await db.createCenter(tenant, 'C1');
  await mkUser('trab', { role: 'TRABAJADOR', scope: 'P' });
  await mkUser('admin-nomfa', { role: 'EMPRESA_ADMIN' });
  await mkUser('admin-mfa', { role: 'EMPRESA_ADMIN', requireTotp: true });
  await mkUser('revoca', { role: 'TRABAJADOR', scope: 'P' });
  await mkUser('lock', { role: 'TRABAJADOR', scope: 'P' });
});

after(async () => {
  await browser?.close();
  for (const u of created) await kc.deleteUser(u).catch(() => {});
});

// ---------------------------------------------------------------- AUTH-01
test('AUTH-01 · contrasena incorrecta y usuario inexistente dan el MISMO error generico', async () => {
  const messages = [];
  for (const [username, password] of [[U('trab'), 'incorrecta-1234'], [`no-existe-${RUN}`, 'incorrecta-1234']]) {
    const context = await browser.newContext({ baseURL: cfg.backend });
    const page = await context.newPage();
    await page.goto('/api/auth/login');
    await page.fill('input[name="username"]', username);
    await page.fill('input[name="password"]', password);
    await page.click('#kc-login');
    await page.waitForLoadState('load');
    assert.match(page.url(), /\/realms\/jornada\//, 'sigue en el proveedor de identidad');
    const text = (await page.innerText('body')).replace(/\s+/g, ' ');
    messages.push(text.match(/(no válid|incorrect|inválid)[^.]*/i)?.[0] ?? text.slice(0, 200));
    const s = await (await context.request.get('/api/session')).json();
    assert.equal(s.authenticated, false);
    await context.close();
  }
  assert.equal(messages[0], messages[1], 'el mensaje no distingue usuario inexistente de contrasena mala');
});

test('AUTH-01 · tras 5 fallos la cuenta se bloquea temporalmente y ni la contrasena correcta entra', async () => {
  for (let i = 0; i < 6; i++) {
    const context = await browser.newContext({ baseURL: cfg.backend });
    const page = await context.newPage();
    await page.goto('/api/auth/login');
    await page.fill('input[name="username"]', U('lock'));
    await page.fill('input[name="password"]', `mala-${i}-${RUN}`);
    await page.click('#kc-login');
    await page.waitForLoadState('load');
    await context.close();
  }
  const context = await browser.newContext({ baseURL: cfg.backend });
  const page = await context.newPage();
  await page.goto('/api/auth/login');
  await page.fill('input[name="username"]', U('lock'));
  await page.fill('input[name="password"]', PW);   // la correcta
  await page.click('#kc-login');
  await page.waitForLoadState('load');
  assert.match(page.url(), /\/realms\/jornada\//, 'la contrasena correcta tampoco entra durante el bloqueo');
  assert.equal((await (await context.request.get('/api/session')).json()).authenticated, false);
  await context.close();
});

// -------------------------------------------------------------- sin sesion
test('sin sesion, la API responde 401 y no 500 ni redireccion', async () => {
  const context = await browser.newContext({ baseURL: cfg.backend });
  const res = await context.request.post('/api/attendance/events', {
    data: { employeeId: db.uuid(), centerId: center, action: 'ENTRADA', idempotencyKey: db.uuid(), source: 'WEB' },
    headers: { 'X-Tenant-Id': tenant }, maxRedirects: 0 });
  assert.equal(res.status(), 401);
  assert.equal((await res.json()).code, 'NO_AUTENTICADO');
  await context.close();
});

// ------------------------------------------------------- higiene de sesion
test('la cookie de sesion es HttpOnly + SameSite=Lax y el navegador nunca ve un token', async () => {
  const { context, page } = await login(browser, { base: cfg.backend, username: U('trab'), password: PW });
  const cookie = (await context.cookies()).find(c => c.name === 'q_session');
  assert.ok(cookie, 'existe la cookie de sesion');
  assert.equal(cookie.httpOnly, true);
  assert.equal(cookie.sameSite, 'Lax');
  assert.ok(cookie.value.length >= 43 && !cookie.value.includes('.'), 'es un id opaco, no un JWT');

  const body = JSON.stringify(await (await context.request.get('/api/session')).json());
  assert.doesNotMatch(body, /eyJ[A-Za-z0-9_-]{10,}/, 'la respuesta no contiene ningun JWT');
  assert.doesNotMatch(body, /access|refresh|id_token/i);

  const storage = await page.evaluate(() => JSON.stringify({ l: { ...localStorage }, s: { ...sessionStorage } }));
  assert.doesNotMatch(storage, /eyJ/);
  const headers = (await context.request.get('/api/session')).headers();
  assert.equal(headers['cache-control'], 'no-store');
  assert.equal(headers['x-content-type-options'], 'nosniff');
  assert.equal(headers['x-frame-options'], 'DENY');
  assert.match(headers['content-security-policy'], /default-src 'self'/);
  await context.close();
});

// ----------------------------------------------------------------- AUTH-04
test('AUTH-04 · una mutacion sin token CSRF, con token falso o desde otro origen se rechaza', async () => {
  const { context } = await login(browser, { base: cfg.backend, username: U('trab'), password: PW });
  const api = context.request, u = users.trab;
  const good = await csrfOf(api);
  assert.ok(good && good.length >= 40);

  let r = await punch(api, u, 'ENTRADA', db.uuid());
  assert.equal(r.status(), 403); assert.equal((await r.json()).code, 'CSRF_TOKEN');
  r = await punch(api, u, 'ENTRADA', db.uuid(), { 'X-XSRF-TOKEN': 'falso' });
  assert.equal(r.status(), 403); assert.equal((await r.json()).code, 'CSRF_TOKEN');
  r = await punch(api, u, 'ENTRADA', db.uuid(), { 'X-XSRF-TOKEN': good, Origin: 'http://evil.test' });
  assert.equal(r.status(), 403); assert.equal((await r.json()).code, 'CSRF_ORIGEN');

  // El token de OTRA sesion no vale en esta (esta ligado a la cookie).
  const other = await login(browser, { base: cfg.backend, username: U('trab'), password: PW });
  const foreign = await csrfOf(other.context.request);
  assert.notEqual(foreign, good);
  r = await punch(api, u, 'ENTRADA', db.uuid(), { 'X-XSRF-TOKEN': foreign });
  assert.equal(r.status(), 403);
  await other.context.close();
  await context.close();
});

// --------------------------------------------- fichaje real con sesion real
test('ATT · un trabajador ficha de verdad con su sesion: ENTRADA 201, repetida 409, SALIDA 201', async () => {
  const { context } = await login(browser, { base: cfg.backend, username: U('trab'), password: PW });
  const api = context.request, u = users.trab;
  const h = { 'X-XSRF-TOKEN': await csrfOf(api) };
  const key = db.uuid();

  let r = await punch(api, u, 'ENTRADA', key, h);
  assert.equal(r.status(), 201, await r.text());
  const first = await r.json();
  assert.equal(first.state, 'TRABAJANDO');
  assert.match(first.reference, /^JL-/);

  r = await punch(api, u, 'ENTRADA', key, h);                 // doble clic: misma clave
  assert.equal(r.status(), 201); assert.equal((await r.json()).eventId, first.eventId);

  r = await punch(api, u, 'ENTRADA', db.uuid(), h);           // otra clave: transicion invalida
  assert.equal(r.status(), 409); assert.equal((await r.json()).details.estadoActual, 'TRABAJANDO');

  r = await punch(api, u, 'SALIDA', db.uuid(), h);
  assert.equal(r.status(), 201); assert.equal((await r.json()).state, 'FUERA');

  const other = { ...u, employee: users['admin-mfa'].employee };   // empleado ajeno
  r = await punch(api, other, 'ENTRADA', db.uuid(), h);
  assert.equal(r.status(), 404, 'un empleado ajeno no se revela: 404');
  await context.close();
});

// ----------------------------------------------------------------- TEN-02
test('TEN-02 · pedir otro tenant con una sesion valida se deniega sin revelar nada', async () => {
  const { context } = await login(browser, { base: cfg.backend, username: U('trab'), password: PW });
  const api = context.request, h = { 'X-XSRF-TOKEN': await csrfOf(api) };
  for (const t of [otherTenant, db.uuid()]) {
    const r = await punch(api, users.trab, 'ENTRADA', db.uuid(), { ...h, 'X-Tenant-Id': t });
    assert.equal(r.status(), 403);
    assert.equal((await r.json()).code, 'SIN_ACCESO', 'misma respuesta exista o no el tenant');
  }
  let r = await punch(api, users.trab, 'ENTRADA', db.uuid(), { ...h, 'X-Tenant-Id': null });
  assert.equal(r.status(), 400); assert.equal((await r.json()).code, 'TENANT_REQUERIDO');
  r = await punch(api, users.trab, 'ENTRADA', db.uuid(), { ...h, 'X-Tenant-Id': 'no-es-uuid' });
  assert.equal(r.status(), 400); assert.equal((await r.json()).code, 'TENANT_INVALIDO');
  await context.close();
});

// ----------------------------------------------------------------- AUTH-02
test('AUTH-02 · un administrador sin TOTP no accede hasta activar el segundo factor', async () => {
  const { context } = await login(browser, { base: cfg.backend, username: U('admin-nomfa'), password: PW });
  const api = context.request;
  const s = await (await api.get('/api/session')).json();
  assert.equal(s.authenticated, true);
  assert.equal(s.mfa, false);
  const r = await punch(api, users['admin-nomfa'], 'ENTRADA', db.uuid(),
    { 'X-XSRF-TOKEN': s.csrfToken });
  assert.equal(r.status(), 403);
  assert.equal((await r.json()).code, 'MFA_REQUERIDO');
  await context.close();
});

test('AUTH-02 · enrolar TOTP no basta en esa sesion; el siguiente login con codigo si da acceso', async () => {
  const first = await login(browser, { base: cfg.backend, username: U('admin-mfa'), password: PW });
  assert.ok(first.otpSecret, 'se enrolo el TOTP en el flujo real de Keycloak');
  let s = await (await first.context.request.get('/api/session')).json();
  assert.equal(s.authenticated, true);
  assert.equal(s.mfa, false, 'la sesion que enrola no uso el segundo factor');
  let r = await punch(first.context.request, users['admin-mfa'], 'ENTRADA', db.uuid(), { 'X-XSRF-TOKEN': s.csrfToken });
  assert.equal(r.status(), 403); assert.equal((await r.json()).code, 'MFA_REQUERIDO');
  await first.context.close();

  // Ahora Keycloak exige el codigo en cada login.
  await assert.rejects(login(browser, { base: cfg.backend, username: U('admin-mfa'), password: PW }),
    /pide TOTP/, 'sin el secreto no se puede completar el login');
  const again = await login(browser, { base: cfg.backend, username: U('admin-mfa'), password: PW, otpSecret: first.otpSecret });
  s = await (await again.context.request.get('/api/session')).json();
  assert.equal(s.mfa, true, 'el claim amr del token prueba que se uso el codigo');
  r = await punch(again.context.request, users['admin-mfa'], 'ENTRADA', db.uuid(), { 'X-XSRF-TOKEN': s.csrfToken });
  assert.equal(r.status(), 201, await r.text());
  await again.context.close();
});

// ----------------------------------------------------------------- AUTH-03
test('AUTH-03 · revocar el rol o la membresia surte efecto en la siguiente peticion, con la sesion viva', async () => {
  const { context } = await login(browser, { base: cfg.backend, username: U('revoca'), password: PW });
  const api = context.request, u = users.revoca;
  const h = { 'X-XSRF-TOKEN': await csrfOf(api) };
  let r = await punch(api, u, 'ENTRADA', db.uuid(), h);
  assert.equal(r.status(), 201);

  await db.revokeRole(tenant, u.roleId);
  r = await punch(api, u, 'SALIDA', db.uuid(), h);
  assert.equal(r.status(), 403, 'sin rol no hay permiso aunque la sesion OIDC siga viva');
  assert.equal((await api.get('/api/session')).status(), 200, 'la sesion sigue existiendo');

  await db.revokeMembership(tenant, u.membership);
  r = await punch(api, u, 'SALIDA', db.uuid(), h);
  assert.equal(r.status(), 403);
  assert.equal((await r.json()).code, 'SIN_ACCESO');
  await context.close();
});

// ------------------------------------------------------------------ logout
test('el logout invalida la sesion EN EL SERVIDOR: reutilizar la cookie ya no sirve', async () => {
  const { context } = await login(browser, { base: cfg.backend, username: U('trab'), password: PW });
  const cookie = (await context.cookies()).find(c => c.name === 'q_session');
  const before = await db.sessionCount();
  const csrf = await csrfOf(context.request);

  const out = await context.request.post('/api/auth/logout', { headers: { 'X-XSRF-TOKEN': csrf } });
  assert.equal(out.status(), 200);
  assert.match((await out.json()).logoutUrl, /\/protocol\/openid-connect\/logout\?/);
  assert.equal(await db.sessionCount(), before - 1, 'la fila de sesion se borro');

  // Un atacante que hubiera copiado la cookie no obtiene nada.
  const replay = await browser.newContext({ baseURL: cfg.backend });
  await replay.addCookies([{ name: 'q_session', value: cookie.value, url: cfg.backend }]);
  const spa = { 'X-Requested-With': 'JavaScript' };
  const sess = await replay.request.get('/api/session', { headers: spa, maxRedirects: 0 });
  const authenticated = sess.status() === 200 && (await sess.json()).authenticated === true;
  assert.equal(authenticated, false, `la cookie robada no autentica (estado ${sess.status()})`);
  const r = await replay.request.post('/api/attendance/events', {
    data: {}, headers: { ...spa, 'X-Tenant-Id': tenant, 'X-XSRF-TOKEN': csrf }, maxRedirects: 0 });
  assert.notEqual(r.status(), 201);
  assert.ok([302, 401, 403, 499].includes(r.status()), `estado inesperado ${r.status()}`);
  await replay.close();
  await context.close();
});
