package local.jornada.common;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.Permission;
import local.jornada.authz.ScopeSet;
import local.jornada.authz.Target;

/**
 * Punto de entrada de los endpoints para obtener el contexto y comprobar permisos.
 * La UI nunca decide: cada endpoint pasa por aqui. Dos formas de rechazo, a proposito
 * distintas: 403 SIN_PERMISO (no tiene el permiso en ningun ambito) y 404
 * NO_ENCONTRADO (lo tiene pero el recurso queda fuera de su ambito; no se confirma
 * que exista, spec §5).
 */
@RequestScoped
public class Guard {

    @Inject
    CurrentUser currentUser;

    @Inject
    Access access;

    public AuthContext ctx() {
        return currentUser.require();
    }

    public AuthContext require(Permission permission) {
        return access.require(ctx(), permission);
    }

    public AuthContext require(Permission permission, Target target) {
        return access.require(ctx(), permission, target);
    }

    public ScopeSet scopes(AuthContext ctx, Permission permission) {
        return access.scopes(ctx, permission);
    }
}
