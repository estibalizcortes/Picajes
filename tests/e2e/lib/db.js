// Acceso a PostgreSQL para fixtures y comprobaciones. Usa el rol propietario, que
// tambien esta sujeto a FORCE ROW LEVEL SECURITY: cada operacion declara su tenant.
const { Client } = require('pg');
const crypto = require('crypto');
const cfg = require('./env');

async function connect() {
  const secrets = cfg.db();
  const c = new Client({
    host: '127.0.0.1', port: 5432, database: cfg.dbName,
    user: 'jornada_owner', password: secrets.JORNADA_DB_OWNER_PASSWORD,
  });
  await c.connect();
  return c;
}

const uuid = () => crypto.randomUUID();

/** Ejecuta `work(client)` en una transaccion, opcionalmente dentro de un tenant. */
async function tx(tenantId, work) {
  const c = await connect();
  try {
    await c.query('begin');
    if (tenantId) await c.query("select set_config('app.current_tenant', $1, true)", [tenantId]);
    const r = await work(c);
    await c.query('commit');
    return r;
  } catch (e) {
    await c.query('rollback').catch(() => {});
    throw e;
  } finally {
    await c.end();
  }
}

async function createTenant(name) {
  const id = uuid();
  await tx(null, c => c.query(
    'insert into tenant (id, legal_name, commercial_name) values ($1,$2,$3)', [id, `${name} SL`, name]));
  return id;
}

async function createIdentity(username) {
  const id = uuid();
  await tx(null, c => c.query('insert into identity (id, username) values ($1,$2)', [id, username]));
  return id;
}

async function createCenter(tenantId, code) {
  const id = uuid();
  await tx(tenantId, c => c.query(
    'insert into center (tenant_id,id,code,name) values ($1,$2,$3,$4)', [tenantId, id, code, `Centro ${code}`]));
  return id;
}

async function createEmployee(tenantId, centerId, code) {
  const id = uuid();
  await tx(tenantId, async c => {
    await c.query('insert into employee (tenant_id,id,employee_code,display_name) values ($1,$2,$3,$4)',
      [tenantId, id, code, `Empleado ${code}`]);
    await c.query('insert into employment_period (tenant_id,id,employee_id,start_date) values ($1,$2,$3,$4)',
      [tenantId, uuid(), id, '2026-01-01']);
    await c.query('insert into center_assignment (tenant_id,id,employee_id,center_id,from_date) values ($1,$2,$3,$4,$5)',
      [tenantId, uuid(), id, centerId, '2026-01-01']);
  });
  return id;
}

async function createMembership(tenantId, identityId, employeeId = null) {
  const id = uuid();
  await tx(tenantId, c => c.query(
    'insert into membership (tenant_id,id,identity_id,employee_id) values ($1,$2,$3,$4)',
    [tenantId, id, identityId, employeeId]));
  return id;
}

async function grantRole(tenantId, membershipId, role, scopeType = 'T', scopeId = null) {
  const id = uuid();
  await tx(tenantId, c => c.query(
    'insert into role_assignment (tenant_id,id,membership_id,role_code,scope_type,scope_id,valid_from) values ($1,$2,$3,$4,$5,$6,$7)',
    [tenantId, id, membershipId, role, scopeType, scopeId, '2026-01-01']));
  return id;
}

async function revokeRole(tenantId, roleId) {
  await tx(tenantId, c => c.query('update role_assignment set revoked_at = now() where id = $1', [roleId]));
}

async function revokeMembership(tenantId, membershipId) {
  await tx(tenantId, c => c.query(
    "update membership set status='REVOCADA', revoked_at=now() where id=$1", [membershipId]));
}

async function sessionCount() {
  return tx(null, async c => Number((await c.query('select count(*) from app_session')).rows[0].count));
}

module.exports = {
  tx, uuid, createTenant, createIdentity, createCenter, createEmployee,
  createMembership, grantRole, revokeRole, revokeMembership, sessionCount,
};
