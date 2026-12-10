package local.jornada.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.oidc.AuthorizationCodeTokens;
import io.quarkus.oidc.OidcRequestContext;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.TokenStateManager;
import io.quarkus.security.AuthenticationFailedException;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

/**
 * Sesion del BFF guardada en el servidor. La cookie del navegador contiene solo
 * un identificador opaco de 256 bits; los tokens OIDC se cifran y viven en
 * {@code app_session}. Consecuencias que importan:
 * <ul>
 *   <li>el navegador nunca ve un token (spec §2);</li>
 *   <li>el logout y la revocacion invalidan la sesion de inmediato borrando la fila;</li>
 *   <li>caducidad por inactividad (30 min) y por antiguedad (12 h), configurables.</li>
 * </ul>
 */
@ApplicationScoped
@Alternative
@Priority(1)
public class DbTokenStateManager implements TokenStateManager {

    private final SecureRandom random = new SecureRandom();

    @Inject
    AgroalDataSource dataSource;

    @Inject
    SessionCrypto crypto;

    @Inject
    ObjectMapper json;

    @Inject
    Clock clock;

    @ConfigProperty(name = "jornada.session.idle-seconds", defaultValue = "1800")
    long idleSeconds;

    @ConfigProperty(name = "jornada.session.max-seconds", defaultValue = "43200")
    long maxSeconds;

    @Override
    public Uni<String> createTokenState(RoutingContext rc, OidcTenantConfig config,
                                        AuthorizationCodeTokens tokens,
                                        OidcRequestContext<String> requestContext) {
        return blocking(() -> {
            byte[] id = new byte[32];
            random.nextBytes(id);
            String sessionId = Base64.getUrlEncoder().withoutPadding().encodeToString(id);
            byte[] blob = crypto.encrypt(serialize(tokens));
            Instant now = clock.instant();
            try (Connection c = dataSource.getConnection();
                 PreparedStatement ps = c.prepareStatement(
                         "insert into app_session (id, tokens_enc, subject, created_at, last_seen_at)"
                                 + " values (?, ?, ?, ?, ?)")) {
                ps.setString(1, sessionId);
                ps.setBytes(2, blob);
                ps.setString(3, subjectOf(tokens));
                ps.setTimestamp(4, Timestamp.from(now));
                ps.setTimestamp(5, Timestamp.from(now));
                ps.executeUpdate();
            }
            return sessionId;
        });
    }

    @Override
    public Uni<AuthorizationCodeTokens> getTokens(RoutingContext rc, OidcTenantConfig config,
                                                  String sessionId,
                                                  OidcRequestContext<AuthorizationCodeTokens> requestContext) {
        return blocking(() -> {
            try (Connection c = dataSource.getConnection()) {
                byte[] blob;
                Instant created;
                Instant lastSeen;
                try (PreparedStatement ps = c.prepareStatement(
                        "select tokens_enc, created_at, last_seen_at from app_session where id = ?")) {
                    ps.setString(1, sessionId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new AuthenticationFailedException("sesion inexistente");
                        }
                        blob = rs.getBytes(1);
                        created = rs.getTimestamp(2).toInstant();
                        lastSeen = rs.getTimestamp(3).toInstant();
                    }
                }
                Instant now = clock.instant();
                if (Duration.between(lastSeen, now).getSeconds() > idleSeconds
                        || Duration.between(created, now).getSeconds() > maxSeconds) {
                    delete(c, sessionId);
                    throw new AuthenticationFailedException("sesion caducada");
                }
                touch(c, sessionId, now);
                return deserialize(crypto.decrypt(blob));
            }
        });
    }

    @Override
    public Uni<Void> deleteTokens(RoutingContext rc, OidcTenantConfig config, String sessionId,
                                  OidcRequestContext<Void> requestContext) {
        return blocking(() -> {
            try (Connection c = dataSource.getConnection()) {
                delete(c, sessionId);
            }
            return null;
        });
    }

    // ------------------------------------------------------------------ apoyo

    private void delete(Connection c, String sessionId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("delete from app_session where id = ?")) {
            ps.setString(1, sessionId);
            ps.executeUpdate();
        }
    }

    /** Escritura como maximo una vez por minuto: evita un UPDATE por peticion. */
    private void touch(Connection c, String sessionId, Instant now) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "update app_session set last_seen_at = ? where id = ? and last_seen_at < ?")) {
            ps.setTimestamp(1, Timestamp.from(now));
            ps.setString(2, sessionId);
            ps.setTimestamp(3, Timestamp.from(now.minusSeconds(60)));
            ps.executeUpdate();
        }
    }

    private byte[] serialize(AuthorizationCodeTokens t) {
        try {
            return json.writeValueAsBytes(Map.of(
                    "id", nullToEmpty(t.getIdToken()),
                    "access", nullToEmpty(t.getAccessToken()),
                    "refresh", nullToEmpty(t.getRefreshToken()),
                    "expiresIn", t.getAccessTokenExpiresIn() == null ? 0L : t.getAccessTokenExpiresIn(),
                    "scope", nullToEmpty(t.getAccessTokenScope())));
        } catch (Exception e) {
            throw new IllegalStateException("no se pudo serializar la sesion", e);
        }
    }

    @SuppressWarnings("unchecked")
    private AuthorizationCodeTokens deserialize(byte[] plain) {
        try {
            Map<String, Object> m = json.readValue(plain, Map.class);
            long expires = ((Number) m.get("expiresIn")).longValue();
            return new AuthorizationCodeTokens(emptyToNull((String) m.get("id")),
                    emptyToNull((String) m.get("access")), emptyToNull((String) m.get("refresh")),
                    expires == 0L ? null : expires, emptyToNull((String) m.get("scope")));
        } catch (Exception e) {
            throw new IllegalStateException("no se pudo leer la sesion", e);
        }
    }

    /** Claim sub del id token, solo para poder revocar por persona. */
    private String subjectOf(AuthorizationCodeTokens t) {
        try {
            String[] parts = t.getIdToken().split("\\.");
            Map<?, ?> claims = json.readValue(Base64.getUrlDecoder().decode(parts[1]), Map.class);
            return (String) claims.get("sub");
        } catch (Exception e) {
            return null;
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    @FunctionalInterface
    private interface SqlSupplier<T> {
        T get() throws Exception;
    }

    private <T> Uni<T> blocking(SqlSupplier<T> supplier) {
        return Uni.createFrom().item(() -> {
            try {
                return supplier.get();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("fallo en el almacen de sesiones", e);
            }
        }).runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
    }
}
