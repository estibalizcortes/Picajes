// TOTP RFC 6238 (HMAC-SHA1, 6 digitos, 30 s). La clave es el texto UTF-8 del secreto
// crudo que Keycloak guarda al enrolar (campo oculto totpSecret).
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const PERIOD = 30;

function hotp(secret, counter, digits = 6) {
  const buf = Buffer.alloc(8);
  buf.writeBigUInt64BE(BigInt(counter));
  const h = crypto.createHmac('sha1', Buffer.from(secret, 'utf8')).update(buf).digest();
  const off = h[h.length - 1] & 0x0f;
  const code = ((h[off] & 0x7f) << 24) | (h[off + 1] << 16) | (h[off + 2] << 8) | h[off + 3];
  return String(code % 10 ** digits).padStart(digits, '0');
}

/** Codigo para un instante dado (pruebas con vectores RFC). */
function totp(secret, atMs = Date.now()) {
  return hotp(secret, Math.floor(atMs / 1000 / PERIOD));
}

// Keycloak no admite reutilizar un codigo de la misma ventana. Se recuerda el
// ultimo contador usado por secreto (en disco, para sobrevivir entre procesos).
const STATE = path.join(__dirname, '..', '.otp-state.json');
const key = secret => crypto.createHash('sha256').update(secret).digest('hex').slice(0, 16);
const load = () => { try { return JSON.parse(fs.readFileSync(STATE, 'utf8')); } catch { return {}; } };

/** Codigo valido y NO usado antes; espera a la ventana siguiente si hace falta. */
async function freshOtp(secret) {
  const state = load();
  const k = key(secret);
  let counter = Math.floor(Date.now() / 1000 / PERIOD);
  if (state[k] !== undefined && state[k] >= counter) {
    if (state[k] + 1 <= counter + 1) {
      counter = state[k] + 1;                       // ventana siguiente (look-ahead 1)
    } else {
      const wait = ((counter + 1) * PERIOD * 1000) - Date.now() + 500;
      await new Promise(r => setTimeout(r, wait));
      counter = Math.floor(Date.now() / 1000 / PERIOD);
    }
  }
  state[k] = counter;
  fs.writeFileSync(STATE, JSON.stringify(state));
  return hotp(secret, counter);
}

module.exports = { totp, freshOtp };
