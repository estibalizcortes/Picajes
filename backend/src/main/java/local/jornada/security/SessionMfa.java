package local.jornada.security;

import org.eclipse.microprofile.jwt.JsonWebToken;

import java.util.Collection;

/**
 * Indica si ESTA sesion se autentico con segundo factor. Se decide mirando el
 * claim {@code amr} (Authentication Method Reference) que emite Keycloak a partir
 * de la configuracion del autenticador OTP del flujo de login, no un indicador
 * guardado en la aplicacion: un usuario con TOTP enrolado que inicia sesion sin
 * usarlo no pasa. {@code acr} no sirve: vale "1" aunque se haya usado OTP.
 */
final class SessionMfa {

    private SessionMfa() {
    }

    static boolean satisfied(JsonWebToken idToken) {
        Object amr = idToken.getClaim("amr");
        if (amr instanceof Collection<?> methods) {
            // Los elementos de un JsonArray conservan las comillas en toString().
            return methods.stream()
                    .anyMatch(m -> "otp".equals(String.valueOf(m).replace("\"", "")));
        }
        return amr != null && "otp".equals(String.valueOf(amr).replace("\"", ""));
    }
}
