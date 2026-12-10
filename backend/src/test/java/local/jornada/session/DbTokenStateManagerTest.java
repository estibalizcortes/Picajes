package local.jornada.session;

import io.quarkus.oidc.AuthorizationCodeTokens;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import local.jornada.attendance.TestClock;
import local.jornada.tenancy.LocalDatabase;
import local.jornada.tenancy.LocalDbTestProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sesion del BFF en servidor: caducidad, borrado y cifrado en reposo. */
@QuarkusTest
@TestProfile(LocalDbTestProfile.class)
@EnabledIf("local.jornada.session.DbTokenStateManagerTest#databaseAvailable")
class DbTokenStateManagerTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    @Inject
    DbTokenStateManager manager;

    private static String fakeIdToken() {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString("{\"sub\":\"sujeto-de-prueba\"}".getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".firma";
    }

    private static AuthorizationCodeTokens tokens() {
        return new AuthorizationCodeTokens(fakeIdToken(), "ACCESS-TOKEN-SECRETO-123",
                "REFRESH-TOKEN-SECRETO-456", 300L, "openid profile");
    }

    private String create() {
        return manager.createTokenState(null, null, tokens(), null).await().indefinitely();
    }

    private AuthorizationCodeTokens get(String id) {
        return manager.getTokens(null, null, id, null).await().indefinitely();
    }

    private void setTimes(String id, Instant created, Instant lastSeen) throws SQLException {
        try (Connection c = LocalDatabase.asOwner();
             PreparedStatement ps = c.prepareStatement(
                     "update app_session set created_at = ?, last_seen_at = ? where id = ?")) {
            ps.setTimestamp(1, Timestamp.from(created));
            ps.setTimestamp(2, Timestamp.from(lastSeen));
            ps.setString(3, id);
            ps.executeUpdate();
            c.commit();
        }
    }

    private boolean exists(String id) throws SQLException {
        try (Connection c = LocalDatabase.asApp();
             PreparedStatement ps = c.prepareStatement("select 1 from app_session where id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    @Test
    @DisplayName("crea una sesion con id opaco y recupera los mismos tokens")
    void roundTrip() {
        String id = create();
        assertThat(id).hasSizeGreaterThanOrEqualTo(43).matches("[A-Za-z0-9_-]+");
        AuthorizationCodeTokens back = get(id);
        assertThat(back.getAccessToken()).isEqualTo("ACCESS-TOKEN-SECRETO-123");
        assertThat(back.getRefreshToken()).isEqualTo("REFRESH-TOKEN-SECRETO-456");
        assertThat(back.getIdToken()).isEqualTo(fakeIdToken());
        assertThat(back.getAccessTokenExpiresIn()).isEqualTo(300L);
    }

    @Test
    @DisplayName("los tokens no quedan en claro en la base de datos")
    void cifradoEnReposo() throws SQLException {
        String id = create();
        try (Connection c = LocalDatabase.asApp();
             PreparedStatement ps = c.prepareStatement("select tokens_enc from app_session where id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                String raw = new String(rs.getBytes(1), StandardCharsets.ISO_8859_1);
                assertThat(raw).doesNotContain("ACCESS-TOKEN").doesNotContain("REFRESH-TOKEN");
            }
        }
    }

    @Test
    @DisplayName("dos sesiones reciben ids distintos")
    void idsUnicos() {
        assertThat(create()).isNotEqualTo(create());
    }

    @Test
    @DisplayName("una sesion inexistente falla la autenticacion")
    void inexistente() {
        assertThatThrownBy(() -> get("no-existe"))
                .isInstanceOf(AuthenticationFailedException.class);
    }

    @Test
    @DisplayName("caduca por inactividad (30 min) y se borra la fila")
    void caducaPorInactividad() throws SQLException {
        String id = create();
        Instant now = TestClock.NOW;
        setTimes(id, now.minusSeconds(3600), now.minusSeconds(31 * 60));
        assertThatThrownBy(() -> get(id)).isInstanceOf(AuthenticationFailedException.class);
        assertThat(exists(id)).isFalse();
    }

    @Test
    @DisplayName("una sesion activa dentro de 30 min sigue valida")
    void noCaducaAntesDeTiempo() throws SQLException {
        String id = create();
        Instant now = TestClock.NOW;
        setTimes(id, now.minusSeconds(3600), now.minusSeconds(29 * 60));
        assertThat(get(id).getAccessToken()).isEqualTo("ACCESS-TOKEN-SECRETO-123");
    }

    @Test
    @DisplayName("caduca por antiguedad maxima (12 h) aunque este activa")
    void caducaPorAntiguedad() throws SQLException {
        String id = create();
        Instant now = TestClock.NOW;
        setTimes(id, now.minusSeconds(12 * 3600 + 60), now.minusSeconds(10));
        assertThatThrownBy(() -> get(id)).isInstanceOf(AuthenticationFailedException.class);
        assertThat(exists(id)).isFalse();
    }

    @Test
    @DisplayName("el logout borra la sesion y no se puede reutilizar el id")
    void logoutInvalida() throws SQLException {
        String id = create();
        manager.deleteTokens(null, null, id, null).await().indefinitely();
        assertThat(exists(id)).isFalse();
        assertThatThrownBy(() -> get(id)).isInstanceOf(AuthenticationFailedException.class);
    }

    @Test
    @DisplayName("borrar una sesion ya borrada no falla (logout idempotente)")
    void logoutIdempotente() {
        String id = create();
        manager.deleteTokens(null, null, id, null).await().indefinitely();
        manager.deleteTokens(null, null, id, null).await().indefinitely();
    }
}
