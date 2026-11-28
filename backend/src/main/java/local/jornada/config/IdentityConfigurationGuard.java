package local.jornada.config;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Optional;
import java.util.Set;

/**
 * La aplicacion se NIEGA a arrancar en demo o prod-local sin proveedor OIDC
 * configurado. La especificacion §2 prohibe el fallback a autenticacion casera,
 * asi que la alternativa a Keycloak no es un login propio: es no arrancar.
 */
@ApplicationScoped
public class IdentityConfigurationGuard {

    private static final Logger LOG = Logger.getLogger(IdentityConfigurationGuard.class);
    private static final Set<String> PROFILES_QUE_EXIGEN_OIDC = Set.of("demo", "prod-local", "prod");

    @ConfigProperty(name = "quarkus.profile", defaultValue = "dev")
    String profile;

    @ConfigProperty(name = "quarkus.oidc.auth-server-url")
    Optional<String> authServerUrl;

    void onStart(@Observes StartupEvent event) {
        boolean oidcConfigurado = authServerUrl.filter(url -> !url.isBlank()).isPresent();
        if (PROFILES_QUE_EXIGEN_OIDC.contains(profile) && !oidcConfigurado) {
            throw new IllegalStateException(
                    "Perfil '" + profile + "' sin quarkus.oidc.auth-server-url. "
                    + "La fase de identidad esta bloqueada (docs/DECISIONES.md D-003): "
                    + "configura un proveedor OIDC aprobado antes de arrancar este perfil.");
        }
        if (!oidcConfigurado) {
            LOG.warn("Identidad OIDC NO configurada: los endpoints autenticados responden 503. "
                    + "Ver docs/DECISIONES.md D-003.");
        }
    }
}
