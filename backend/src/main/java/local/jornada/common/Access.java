package local.jornada.common;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.AuthorizationService;
import local.jornada.authz.Decision;
import local.jornada.authz.Permission;
import local.jornada.authz.ScopeSet;
import local.jornada.authz.Target;

/**
 * Comprobacion de permisos sin estado, usable desde servicios y desde pruebas sin
 * contexto de peticion. {@link Guard} delega aqui.
 */
@ApplicationScoped
public class Access {

    @Inject
    AuthorizationService authorization;

    /** Permiso en algun ambito (listados, altas): 403 si no lo tiene en ninguno. */
    public AuthContext require(AuthContext ctx, Permission permission) {
        if (authorization.scopesFor(ctx, permission).isEmpty()) {
            throw new ApiException(403, "SIN_PERMISO", "no tienes permiso para esta accion");
        }
        return ctx;
    }

    /** Permiso sobre un objetivo: sin permiso 403; con permiso pero fuera de ambito 404. */
    public AuthContext require(AuthContext ctx, Permission permission, Target target) {
        Decision decision = authorization.authorize(ctx, permission, target);
        if (decision.allowed()) {
            return ctx;
        }
        if (authorization.scopesFor(ctx, permission).isEmpty()) {
            throw new ApiException(403, "SIN_PERMISO", "no tienes permiso para esta accion");
        }
        throw ApiException.notFound();
    }

    public ScopeSet scopes(AuthContext ctx, Permission permission) {
        return authorization.scopeSet(ctx, permission);
    }

    public boolean allowed(AuthContext ctx, Permission permission, Target target) {
        return authorization.authorize(ctx, permission, target).allowed();
    }
}
