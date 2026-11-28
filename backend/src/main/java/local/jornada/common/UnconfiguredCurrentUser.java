package local.jornada.common;

import jakarta.enterprise.context.ApplicationScoped;
import local.jornada.authz.AuthContext;

/**
 * Implementacion por defecto: NO HAY identidad. Mientras la fase de identidad
 * este bloqueada (docs/DECISIONES.md D-003) cualquier endpoint autenticado
 * responde 503 en lugar de inventar un login propio, que la especificacion
 * prohibe expresamente. Las pruebas sustituyen este bean por un @Alternative.
 */
@ApplicationScoped
public class UnconfiguredCurrentUser implements CurrentUser {

    @Override
    public AuthContext require() {
        throw new IdentityNotConfiguredException();
    }
}
