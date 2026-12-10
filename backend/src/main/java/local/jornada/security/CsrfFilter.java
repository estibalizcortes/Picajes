package local.jornada.security;

import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Cookie;
import jakarta.ws.rs.ext.Provider;
import local.jornada.common.ApiException;
import local.jornada.session.SessionCrypto;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;

/**
 * Proteccion CSRF de las mutaciones de /api (spec §2):
 * <ol>
 *   <li>el {@code Origin}, si viene, debe estar en la lista permitida;</li>
 *   <li>la peticion debe llevar {@code X-XSRF-TOKEN} igual al HMAC de la cookie de
 *       sesion (doble envio firmado): sin la clave de servidor no se puede forjar,
 *       ni siquiera inyectando cookies desde un subdominio.</li>
 * </ol>
 * Se omite si no hay cookie de sesion (nada que proteger) y para clientes que se
 * autentican por cabecera Authorization (quiosco), que no usan cookies.
 */
@Provider
@Priority(Priorities.AUTHENTICATION + 10)
public class CsrfFilter implements ContainerRequestFilter {

    public static final String HEADER = "X-XSRF-TOKEN";
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    @Inject
    SessionCrypto crypto;

    @ConfigProperty(name = "jornada.session.cookie-name", defaultValue = "q_session")
    String cookieName;

    @ConfigProperty(name = "jornada.allowed-origins",
            defaultValue = "http://127.0.0.1:4200,http://localhost:4200,http://127.0.0.1:8080,http://localhost:8080")
    List<String> allowedOrigins;

    @Override
    public void filter(ContainerRequestContext ctx) {
        // getPath() devuelve "/api/..." con barra inicial; se normaliza para no saltarse
        // la proteccion por comparar mal (defecto detectado en la primera prueba real).
        String path = ctx.getUriInfo().getPath().replaceFirst("^/+", "");
        if (SAFE_METHODS.contains(ctx.getMethod()) || !path.startsWith("api/")) {
            return;
        }
        if (ctx.getHeaderString("Authorization") != null) {
            return;   // cliente sin cookies: no es vulnerable a CSRF
        }
        Cookie session = ctx.getCookies().get(cookieName);
        if (session == null) {
            return;   // sin sesion no hay efecto que forjar; la autorizacion lo rechazara
        }

        String origin = ctx.getHeaderString("Origin");
        if (origin != null && !allowedOrigins.contains(origin)) {
            throw new ApiException(403, "CSRF_ORIGEN", "origen no permitido");
        }

        String sent = ctx.getHeaderString(HEADER);
        String expected = crypto.csrfToken(session.getValue());
        if (sent == null || !MessageDigest.isEqual(
                sent.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(403, "CSRF_TOKEN", "token CSRF ausente o invalido");
        }
    }
}
