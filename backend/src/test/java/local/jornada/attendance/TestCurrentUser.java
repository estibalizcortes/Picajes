package local.jornada.attendance;

import io.quarkus.test.Mock;
import jakarta.enterprise.context.ApplicationScoped;
import local.jornada.authz.AuthContext;
import local.jornada.common.CurrentUser;

/**
 * Identidad inyectada SOLO en el classpath de test. No existe en la aplicacion
 * empaquetada: la especificacion prohibe cualquier login propio (D-003).
 */
@Mock
@ApplicationScoped
public class TestCurrentUser implements CurrentUser {

    private volatile AuthContext context;

    public void set(AuthContext context) {
        this.context = context;
    }

    @Override
    public AuthContext require() {
        if (context == null) {
            throw new IllegalStateException("contexto de prueba no establecido");
        }
        return context;
    }
}
