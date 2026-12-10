// Cliente minimo de la API de administracion de Keycloak para crear y borrar los
// usuarios de las pruebas. Usa el administrador local generado en infra/secrets.
const cfg = require('./env');

async function adminToken() {
  const kc = cfg.kc();
  const res = await fetch(`${cfg.keycloak}/realms/master/protocol/openid-connect/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'password', client_id: 'admin-cli',
      username: kc.KC_BOOTSTRAP_ADMIN_USERNAME, password: kc.KC_BOOTSTRAP_ADMIN_PASSWORD,
    }),
  });
  if (!res.ok) throw new Error(`token de administracion: ${res.status}`);
  return (await res.json()).access_token;
}

async function api(method, p, body) {
  const token = await adminToken();
  const res = await fetch(`${cfg.keycloak}/admin/realms/${cfg.realm}${p}`, {
    method,
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!res.ok && res.status !== 404) throw new Error(`${method} ${p}: ${res.status} ${await res.text()}`);
  return res;
}

async function findUser(username) {
  const res = await api('GET', `/users?username=${encodeURIComponent(username)}&exact=true`);
  const users = await res.json();
  return users[0] || null;
}

/** Crea (o recrea) un usuario con contrasena fija y, si se pide, TOTP obligatorio. */
async function createUser({ username, password, requireTotp = false }) {
  const existing = await findUser(username);
  if (existing) await api('DELETE', `/users/${existing.id}`);
  const res = await api('POST', '/users', {
    username, enabled: true, emailVerified: true, firstName: username, lastName: 'E2E',
    requiredActions: requireTotp ? ['CONFIGURE_TOTP'] : [],
    credentials: [{ type: 'password', value: password, temporary: false }],
  });
  if (res.status !== 201) throw new Error(`no se pudo crear ${username}: ${res.status}`);
  return findUser(username);
}

async function deleteUser(username) {
  const u = await findUser(username);
  if (u) await api('DELETE', `/users/${u.id}`);
}

module.exports = { createUser, deleteUser, findUser };
