package local.jornada.security;

import io.quarkus.oidc.IdToken;
import io.quarkus.oidc.OidcSession;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import local.jornada.authz.AuthContextResolver;
import local.jornada.identity.IdentityDirectory;
import local.jornada.identity.IdentityRecord;
import local.jornada.session.SessionCrypto;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Sesion del BFF. El navegador solo conoce una cookie opaca HttpOnly: aqui no se
 * devuelve ningun token, solo lo que la interfaz necesita para dibujarse. La UI
 * no decide permisos; cada endpoint los vuelve a comprobar en servidor.
 */
@Path("/api")
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    public record MembershipView(UUID tenantId, String name, List<String> roles, boolean employeeLinked) {
    }

    public record SessionView(boolean authenticated, String username, boolean mfa,
                              String csrfToken, List<MembershipView> memberships) {
        static SessionView anonymous() {
            return new SessionView(false, null, false, null, List.of());
        }
    }

    public record LogoutView(String logoutUrl) {
    }

    @Inject
    SecurityIdentity securityIdentity;

    @Inject
    @IdToken
    JsonWebToken idToken;

    @Inject
    OidcCurrentUser currentUser;

    @Inject
    IdentityDirectory directory;

    @Inject
    AuthContextResolver resolver;

    @Inject
    SessionCrypto crypto;

    @Inject
    OidcSession oidcSession;

    @Inject
    RoutingContext routingContext;

    @ConfigProperty(name = "jornada.session.cookie-name", defaultValue = "q_session")
    String cookieName;

    @ConfigProperty(name = "quarkus.oidc.auth-server-url", defaultValue = "")
    String authServerUrl;

    @ConfigProperty(name = "quarkus.oidc.client-id", defaultValue = "jornada-bff")
    String clientId;

    @ConfigProperty(name = "jornada.public-url", defaultValue = "http://127.0.0.1:4200")
    String publicUrl;

    /** Estado de sesion para la SPA. Nunca falla: anonimo es una respuesta valida. */
    @GET
    @Path("/session")
    public SessionView session() {
        if (securityIdentity.isAnonymous() || idToken == null || idToken.getSubject() == null) {
            return SessionView.anonymous();
        }
        IdentityRecord identity;
        try {
            identity = currentUser.identity();
        } catch (RuntimeException e) {
            // Autenticado en el IdP pero sin identidad de aplicacion: no se revela mas.
            return SessionView.anonymous();
        }
        var cookie = routingContext.request().getCookie(cookieName);
        String csrf = cookie == null ? null : crypto.csrfToken(cookie.getValue());
        List<MembershipView> memberships = directory.membershipsOf(identity.id()).stream()
                .map(m -> {
                    var ctx = resolver.resolve(m.tenantId(), identity.id(), false);
                    List<String> roles = ctx.map(c -> c.roles().stream().map(r -> r.role().name()).distinct().sorted().toList())
                            .orElse(List.of());
                    // "Mi jornada" solo si hay un empleado vinculado Y en activo.
                    boolean linked = ctx.map(c -> c.employeeId() != null && c.employeeActive()).orElse(false);
                    return new MembershipView(m.tenantId(), m.commercialName(), roles, linked);
                })
                .toList();
        return new SessionView(true, identity.username(), SessionMfa.satisfied(idToken), csrf, memberships);
    }

    /** Punto de entrada del flujo OIDC: autenticarse aqui dispara el redireccionamiento. */
    @GET
    @Path("/auth/login")
    @Authenticated
    public Response login() {
        return Response.seeOther(URI.create(publicUrl + "/")).build();
    }

    /**
     * Cierra la sesion: borra la fila del servidor (invalidacion inmediata) y
     * devuelve la URL de cierre en el proveedor para terminar tambien su SSO.
     */
    @POST
    @Path("/auth/logout")
    public Response logout() {
        String hint = idToken == null ? null : idToken.getRawToken();
        oidcSession.logout().await().indefinitely();
        String url = authServerUrl + "/protocol/openid-connect/logout"
                + "?client_id=" + enc(clientId)
                + "&post_logout_redirect_uri=" + enc(publicUrl + "/")
                + (hint == null ? "" : "&id_token_hint=" + enc(hint));
        return Response.ok(new LogoutView(url)).build();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
