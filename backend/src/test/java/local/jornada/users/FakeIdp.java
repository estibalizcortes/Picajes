package local.jornada.users;

import io.quarkus.test.Mock;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;

/** Proveedor de identidad en memoria para pruebas de servicio. Solo existe en el classpath de test. */
@Mock
@ApplicationScoped
public class FakeIdp implements IdentityProviderAdmin {

    public record Created(String username, String displayName, String email, String password, boolean totp) {
    }

    public static final Map<String, Created> USERS = new ConcurrentHashMap<>();
    public static final List<String> RESETS = new CopyOnWriteArrayList<>();
    public static final List<String> LOGOUTS = new CopyOnWriteArrayList<>();

    @Override
    public void createUser(String username, String displayName, String email, String temporaryPassword,
                           boolean requireTotp) {
        USERS.put(username, new Created(username, displayName, email, temporaryPassword, requireTotp));
    }

    @Override
    public void resetPassword(String username, String temporaryPassword) {
        RESETS.add(username + ":" + temporaryPassword);
    }

    @Override
    public Optional<String> findSubject(String username) {
        return USERS.containsKey(username) ? Optional.of("sub-" + username) : Optional.empty();
    }

    @Override
    public void logoutUser(String username) {
        LOGOUTS.add(username);
    }
}
