// Carga los secretos locales (infra/secrets, ignorados por Git). Nada se imprime.
const fs = require('fs');
const path = require('path');

const SECRETS = path.join(__dirname, '..', '..', '..', 'infra', 'secrets');

function readEnvFile(name) {
  const file = path.join(SECRETS, name);
  if (!fs.existsSync(file)) throw new Error(`falta infra/secrets/${name}`);
  const out = {};
  for (const line of fs.readFileSync(file, 'utf8').split('\n')) {
    if (!line || line.startsWith('#') || !line.includes('=')) continue;
    const i = line.indexOf('=');
    out[line.slice(0, i).trim()] = line.slice(i + 1).trim();
  }
  return out;
}

const cfg = {
  backend: process.env.JORNADA_E2E_BACKEND || 'http://127.0.0.1:8080',
  keycloak: process.env.JORNADA_E2E_KEYCLOAK || 'http://127.0.0.1:8081',
  realm: 'jornada',
  dbName: process.env.JORNADA_E2E_DB || 'jornada_e2e',
  db: () => readEnvFile('db.env'),
  kc: () => readEnvFile('keycloak.env'),
};

module.exports = cfg;
