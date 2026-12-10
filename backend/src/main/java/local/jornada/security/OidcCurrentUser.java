package local.jornada.security;

import io.quarkus.oidc.IdToken;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.AuthContextResolver;
import local.jornada.authz.RoleCode;
import local.jornada.common.ApiException;
import local.jornada.common.CurrentUser;
import local.jornada.common.IdentityNotConfiguredException;
import local.jornada.identity.IdentityDirectory;
import local.jornada.identity.IdentityRecord;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import java.util.Set;
import java.util.UUID;

/**
 * Contexto de autorizacion de la peticion. El proveedor OIDC solo dice QUIEN eres;
 * el tenant solicitado en {@code X-Tenant-Id} es una peticion, no una verdad: se
 * valida contra la BD dentro de la transaccion de ese tenant, y los roles salen
 * siempre de la BD de aplicacion (spec §2). Una membresia revocada deja de valer
 * en la siguiente peticion aunque la sesion OIDC siga viva (AUTH-03).
 */
@RequestScoped
public class OidcCurrentUser implements CurrentUser {

    public static final String TENANT_HEADER = "X-Tenant-Id";

    /** Todos los roles salvo TRABAJADOR exigen MFA (spec §2). */
    private static final Set<RoleCode> MFA_OPCIONAL = Set.of(RoleCode.TRABAJADOR);

    @Inject
    SecurityIdentity securityIdentity;

    @Inject
    @IdToken
    JsonWebToken idToken;

    @Inject
    RoutingContext routingContext;

    @Inject
    IdentityDirectory directory;

    @Inject
    AuthContextResolver resolver;

    @ConfigProperty(name = "quarkus.oidc.tenant-enabled", defaultValue = "false")
    boolean oidcEnabled;

    private AuthContext cached;

    @Override
    public AuthContext require() {
        if (cached != null) {
            return cached;
        }
        if (!oidcEnabled) {
            throw new IdentityNotConfiguredException();
        }
        IdentityRecord identity = identity();
        UUID tenantId = requestedTenant();

        AuthContext ctx = resolver.resolve(tenantId, identity.id(), false)
                .orElseThrow(ApiException::forbidden);

        boolean needsMfa = ctx.roles().stream().anyMatch(r -> !MFA_OPCIONAL.contains(r.role()));
        if (needsMfa && !SessionMfa.satisfied(idToken)) {
            throw new ApiException(403, "MFA_REQUERIDO",
                    "este perfil exige verificacion en dos pasos (TOTP)");
        }
        cached = ctx;
        return ctx;
    }

    /** Identidad de aplicacion de la sesion, sin exigir tenant. */
    public IdentityRecord identity() {
        if (securityIdentity.isAnonymous() || idToken == null || idToken.getSubject() == null) {
            throw ApiException.unauthenticated();
        }
        String username = idToken.getClaim("preferred_username");
        IdentityRecord record = directory.findBySubject(idToken.getSubject(), username)
                .orElseThrow(ApiException::forbidden);
        if (!record.active()) {
            throw ApiException.forbidden();
        }
        return record;
    }

    private UUID requestedTenant() {
        String raw = routingContext.request().getHeader(TENANT_HEADER);
        if (raw == null || raw.isBlank()) {
            throw ApiException.badRequest("TENANT_REQUERIDO", "falta la cabecera " + TENANT_HEADER);
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("TENANT_INVALIDO", "identificador de empresa invalido");
        }
    }
}
