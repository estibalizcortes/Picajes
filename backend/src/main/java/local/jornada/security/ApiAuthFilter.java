package local.jornada.security;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.ext.Provider;
import local.jornada.common.ApiException;

import java.util.Set;

/**
 * Denegacion por defecto en /api: una peticion anonima no llega a validacion,
 * recursos ni servicios. Solo las rutas de la lista blanca son publicas. Se ejecuta
 * ANTES que el filtro CSRF y que cualquier validacion del cuerpo.
 *
 * <p>Los clientes que se autentican por cabecera Authorization (quiosco, fase
 * posterior) pasan este filtro y los valida su propio mecanismo.
 */
@Provider
@Priority(Priorities.AUTHENTICATION + 5)
public class ApiAuthFilter implements ContainerRequestFilter {

    /** Rutas publicas: estado de sesion, inicio de login y la landing comercial. */
    private static final Set<String> PUBLIC_EXACT = Set.of("api/session", "api/auth/login");
    private static final Set<String> PUBLIC_PREFIX = Set.of("api/public/");

    @Inject
    SecurityIdentity identity;

    @Override
    public void filter(ContainerRequestContext ctx) {
        String path = ctx.getUriInfo().getPath().replaceFirst("^/+", "");
        if (!path.startsWith("api/") || isPublic(path)) {
            return;
        }
        if (ctx.getHeaderString("Authorization") != null) {
            return;   // cliente tecnico: lo valida su mecanismo propio
        }
        if (identity.isAnonymous()) {
            throw ApiException.unauthenticated();
        }
    }

    private static boolean isPublic(String path) {
        return PUBLIC_EXACT.contains(path) || PUBLIC_PREFIX.stream().anyMatch(path::startsWith);
    }
}
