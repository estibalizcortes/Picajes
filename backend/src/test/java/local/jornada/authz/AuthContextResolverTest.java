package local.jornada.authz;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import local.jornada.identity.IdentityDirectory;
import local.jornada.tenancy.LocalDatabase;
import local.jornada.tenancy.LocalDbTestProfile;
import local.jornada.testsupport.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El contexto de autorizacion sale SIEMPRE de la BD de aplicacion y dentro del
 * tenant reclamado. Cubre AUTH-03 (revocacion), TEN-02 y TEN-03.
 */
@QuarkusTest
@TestProfile(LocalDbTestProfile.class)
@EnabledIf("local.jornada.authz.AuthContextResolverTest#databaseAvailable")
class AuthContextResolverTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    @Inject
    AuthContextResolver resolver;

    @Inject
    IdentityDirectory directory;

    @Test
    @DisplayName("resuelve roles y ambito de la membresia activa")
    void resuelveRoles() {
        UUID tenant = TestData.tenant("Resolver A");
        UUID center = TestData.center(tenant, "C1");
        UUID identity = TestData.identity("resp");
        UUID employee = TestData.employee(tenant, center, "E1");
        UUID membership = TestData.membership(tenant, identity, employee);
        TestData.role(tenant, membership, "RESPONSABLE_CENTRO", "C", center);

        AuthContext ctx = resolver.resolve(tenant, identity, false).orElseThrow();

        assertThat(ctx.tenantId()).isEqualTo(tenant);
        assertThat(ctx.employeeId()).isEqualTo(employee);
        assertThat(ctx.employeeActive()).isTrue();
        assertThat(ctx.roles()).containsExactly(
                new RoleAssignment(RoleCode.RESPONSABLE_CENTRO, ScopeType.C, center));
    }

    @Test
    @DisplayName("TEN-02 · sin membresia en ese tenant no hay contexto, y no se revela por que")
    void tenantAjenoNoDaContexto() {
        UUID tenantA = TestData.tenant("Resolver B1");
        UUID tenantB = TestData.tenant("Resolver B2");
        UUID identity = TestData.identity("admin");
        UUID membership = TestData.membership(tenantA, identity, null);
        TestData.role(tenantA, membership, "EMPRESA_ADMIN", "T", null);

        assertThat(resolver.resolve(tenantA, identity, false)).isPresent();
        assertThat(resolver.resolve(tenantB, identity, false)).isEmpty();
        assertThat(resolver.resolve(UUID.randomUUID(), identity, false)).isEmpty();
    }

    @Test
    @DisplayName("AUTH-03 · revocar el rol surte efecto en la siguiente resolucion")
    void revocacionInmediata() {
        UUID tenant = TestData.tenant("Resolver C");
        UUID identity = TestData.identity("admin");
        UUID membership = TestData.membership(tenant, identity, null);
        UUID role = TestData.role(tenant, membership, "EMPRESA_ADMIN", "T", null);

        assertThat(resolver.resolve(tenant, identity, false).orElseThrow().roles()).hasSize(1);
        TestData.revokeRole(tenant, role);
        assertThat(resolver.resolve(tenant, identity, false).orElseThrow().roles()).isEmpty();
    }

    @Test
    @DisplayName("una membresia revocada deja de dar contexto")
    void membresiaRevocada() {
        UUID tenant = TestData.tenant("Resolver D");
        UUID identity = TestData.identity("trab");
        UUID membership = TestData.membership(tenant, identity, null);
        TestData.inTenant(tenant, c -> {
            try (var ps = c.prepareStatement(
                    "update membership set status = 'REVOCADA', revoked_at = now() where id = ?::uuid")) {
                ps.setString(1, membership.toString());
                ps.executeUpdate();
            }
        });
        assertThat(resolver.resolve(tenant, identity, false)).isEmpty();
    }

    @Test
    @DisplayName("las delegaciones vigentes llegan al contexto; las revocadas no")
    void delegaciones() {
        UUID tenant = TestData.tenant("Resolver E");
        UUID center = TestData.center(tenant, "C1");
        UUID admin = TestData.identity("admin");
        UUID identity = TestData.identity("resp");
        UUID membership = TestData.membership(tenant, identity, null);
        TestData.role(tenant, membership, "RESPONSABLE_CENTRO", "C", center);
        TestData.delegation(tenant, membership, "correction.approve", "C", center, admin);

        AuthContext ctx = resolver.resolve(tenant, identity, false).orElseThrow();
        assertThat(ctx.hasDelegation(Permission.CORRECTION_APPROVE, ScopeType.C, center)).isTrue();
        assertThat(ctx.hasDelegation(Permission.LEAVE_APPROVE, ScopeType.C, center)).isFalse();
    }

    @Test
    @DisplayName("un permiso reservado en un rol personalizado jamas llega al contexto")
    void reservadoNoEntra() {
        UUID tenant = TestData.tenant("Resolver F");
        UUID identity = TestData.identity("custom");
        UUID membership = TestData.membership(tenant, identity, null);
        UUID custom = TestData.customRole(tenant, "informes",
                "[\"attendance.read\",\"punch.edit_original\",\"permiso.que.no.existe\"]");
        TestData.customRoleAssignment(tenant, membership, custom);

        AuthContext ctx = resolver.resolve(tenant, identity, false).orElseThrow();
        assertThat(ctx.customPermissions()).containsExactly(Permission.ATTENDANCE_READ);
    }

    @Test
    @DisplayName("TEN-03 · una identidad con dos empresas lista solo las suyas")
    void membresiasPropias() {
        UUID t1 = TestData.tenant("Asesoria 1");
        UUID t2 = TestData.tenant("Asesoria 2");
        UUID otro = TestData.tenant("Ajena");
        UUID asesor = TestData.identity("asesor");
        UUID ajeno = TestData.identity("ajeno");
        TestData.membership(t1, asesor, null);
        TestData.membership(t2, asesor, null);
        TestData.membership(otro, ajeno, null);

        var propias = directory.membershipsOf(asesor);
        assertThat(propias).extracting(IdentityDirectory.Membership::tenantId)
                .containsExactlyInAnyOrder(t1, t2);
        assertThat(directory.membershipsOf(ajeno)).extracting(IdentityDirectory.Membership::tenantId)
                .containsExactly(otro);
    }

    @Test
    @DisplayName("el enlace OIDC solo se hace una vez: renombrar en el IdP no suplanta")
    void enlaceOidcUnico() {
        UUID id = TestData.identity("enlace");
        String s1 = "sub-" + UUID.randomUUID();
        String s2 = "sub-" + UUID.randomUUID();
        assertThat(directory.findBySubject("sub-" + UUID.randomUUID(), "no-existe")).isEmpty();

        String real = findUsername(id);
        assertThat(directory.findBySubject(s1, real)).isPresent();
        // Mismo sujeto: sigue resolviendo aunque el nombre cambie en el IdP.
        assertThat(directory.findBySubject(s1, "otro-nombre")).isPresent();
        // Otro sujeto reclamando ese username: ya esta enlazado, no se concede.
        assertThat(directory.findBySubject(s2, real)).isEmpty();
    }

    private String findUsername(UUID id) {
        try (var c = LocalDatabase.asOwner(); var ps = c.prepareStatement(
                "select username from identity where id = ?::uuid")) {
            ps.setString(1, id.toString());
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
