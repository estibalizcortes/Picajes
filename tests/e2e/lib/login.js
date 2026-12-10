const { freshOtp } = require('./totp');

/**
 * Inicia sesion de verdad contra Keycloak, rellenando sus formularios reales.
 *  - Si Keycloak pide enrolar TOTP (accion obligatoria), enrola de verdad y
 *    devuelve el secreto para poder entrar la proxima vez.
 *  - Si se conoce otpSecret, responde al desafio TOTP.
 * Nunca se desactiva ni se esquiva ningun control del proveedor de identidad.
 */
async function login(browser, { base, username, password, otpSecret }) {
  const context = await browser.newContext({ baseURL: base });
  const page = await context.newPage();
  await page.goto('/api/auth/login');
  await page.waitForSelector('input[name="username"]', { timeout: 20000 });
  await page.fill('input[name="username"]', username);
  await page.fill('input[name="password"]', password);
  await Promise.all([page.waitForNavigation({ waitUntil: 'load', timeout: 20000 }), page.click('#kc-login')]);

  // Tras la contrasena Keycloak puede mostrar: enrolamiento TOTP, desafio TOTP, o terminar.
  const inRealm = () => page.url().includes('/realms/');
  let enrolledSecret = null;
  if (inRealm() && await page.$('#saveTOTPBtn')) {
    // Enrolamiento TOTP: el secreto crudo viaja en el campo oculto totpSecret.
    enrolledSecret = await page.inputValue('input[name="totpSecret"]');
    await page.fill('#totp', await freshOtp(enrolledSecret));
    await page.fill('#userLabel', 'e2e');
    await Promise.all([page.waitForNavigation({ waitUntil: 'load', timeout: 20000 }), page.click('#saveTOTPBtn')]);
  } else if (inRealm() && await page.$('input[name="otp"]')) {
    if (!otpSecret) {
      await context.close();
      throw new Error(`Keycloak pide TOTP para ${username} y no se dispone del secreto`);
    }
    await page.fill('input[name="otp"]', await freshOtp(otpSecret));
    await Promise.all([page.waitForNavigation({ waitUntil: 'load', timeout: 20000 }), page.click('#kc-login')]);
  }

  await page.waitForURL(url => !url.toString().includes('/realms/'), { timeout: 20000 });
  return { context, page, otpSecret: enrolledSecret || otpSecret || null };
}

/**
 * Perfil con MFA obligatorio: la primera sesion ENROLA el TOTP (y no cuenta como verificada);
 * la segunda ya responde al codigo. Devuelve la sesion verificada y el secreto.
 */
async function loginMfa(browser, opts) {
  const first = await login(browser, opts);
  const secret = first.otpSecret;
  await first.context.close();
  const verified = await login(browser, { ...opts, otpSecret: secret });
  return { ...verified, otpSecret: secret };
}

module.exports = { login, loginMfa };
