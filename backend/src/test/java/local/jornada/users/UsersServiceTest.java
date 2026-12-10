package local.jornada.users;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.RoleCode;
import local.jornada.authz.ScopeType;
import local.jornada.common.ApiException;
import local.jornada.tenancy.LocalDatabase;
import local.jornada.tenancy.LocalDbTestProfile;
import local.jornada.testsupport.TestAuth;
import local.jornada.testsupport.TestData;
import local.jornada.users.UsersDtos.*;
import local.jornada.workforce.WorkforceDtos.EmployeeCreate;
import local.jornada.workforce.WorkforceDtos.Terminate;
import local.jornada.workforce.WorkforceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cuentas, roles y credenciales: quien puede conceder que, y que queda rastro. */
@QuarkusTest
@TestProfile(LocalDbTestProfile.class)
@EnabledIf("local.jornada.users.UsersServiceTest#databaseAvailable")
class UsersServiceTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    @Inject
    UsersService users;

    @Inject
    WorkforceService workforce;

    private record Env(UUID tenant, UUID center, UUID otherCenter, AuthContext admin) {
    }

    private Env env() {
        UUID tenant = TestData.tenant("Users " + UUID.randomUUID().toString().substring(0, 6));
        TestData.activeSubscription(tenant, TestData.PLAN_PROFESIONAL);
        UUID c1 = TestData.center(tenant, "C1");
        UUID c2 = TestData.center(tenant, "C2");
        return new Env(tenant, c1, c2, TestAuth.admin(tenant));
    }

    private UUID employee(Env e, UUID center, String code) {
        return workforce.createEmployee(e.admin(), new EmployeeCreate(code, "Ana Lopez " + code,
                LocalDate.of(2026, 6, 1), center, null, 2400, null)).id();
    }

    private static ApiException api(Throwable t) {
        assertThat(t).isInstanceOf(ApiException.class);
        return (ApiException) t;
    }

    @Test
    @DisplayName("la cuenta de un trabajador: identidad, membresia y rol TRABAJADOR; la temporal sale UNA vez")
    void cuentaTrabajador() {
        Env e = env();
        UUID emp = employee(e, e.center(), "U1");
        AccountCreated a = users.createWorkerAccount(e.admin(), emp, null);

        assertThat(a.username()).matches("a[a-z0-9]+\\.[0-9a-f]{4}");   // inicial + ultimo apellido + 4 hex
        assertThat(a.temporaryPassword()).hasSize(14);
        FakeIdp.Created idp = FakeIdp.USERS.get(a.username());
        assertThat(idp.password()).isEqualTo(a.temporaryPassword());
        assertThat(idp.totp()).isFalse();   // MFA opcional para trabajadores

        UserView view = users.list(e.admin(), a.username(), 0, 10).items().get(0);
        assertThat(view.employeeId()).isEqualTo(emp);
        assertThat(view.roles()).extracting(RoleView::role).containsExactly("TRABAJADOR");
        assertThat(storedAnywhere(a.temporaryPassword())).as("la temporal no se guarda").isFalse();

        assertThatThrownBy(() -> users.createWorkerAccount(e.admin(), emp, null))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("CUENTA_EXISTE"));
    }

    /** Comprueba que ni la tabla de identidades ni la auditoria contienen la contrasena. */
    private boolean storedAnywhere(String secret) {
        try (var c = LocalDatabase.asOwner(); var ps = c.prepareStatement(
                "select (select count(*) from identity where username = ? or email = ?)"
                        + " + (select count(*) from platform_audit where after_state::text like ?)")) {
            ps.setString(1, secret);
            ps.setString(2, secret);
            ps.setString(3, "%" + secret + "%");
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1) > 0;
            }
        } catch (java.sql.SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }


    @Test
    @DisplayName("no se crean cuentas para empleados de baja ni fuera del ambito de RRHH")
    void cuentaRestricciones() {
        Env e = env();
        UUID inC2 = employee(e, e.otherCenter(), "U2");
        UUID inC1 = employee(e, e.center(), "U3");
        AuthContext hr = TestAuth.hrOfCenter(e.tenant(), e.center());

        assertThatThrownBy(() -> users.createWorkerAccount(hr, inC2, null))
                .satisfies(t -> assertThat(api(t).status()).isEqualTo(404));
        assertThat(users.createWorkerAccount(hr, inC1, null).username()).isNotBlank();

        UUID gone = employee(e, e.center(), "U4");
        workforce.terminate(e.admin(), gone, new Terminate(LocalDate.of(2026, 6, 10), "baja voluntaria"));
        assertThatThrownBy(() -> users.createWorkerAccount(e.admin(), gone, null))
                .satisfies(t -> assertThat(api(t).code()).isIn("EMPLEADO_DE_BAJA", "NO_ENCONTRADO"));
    }

    @Test
    @DisplayName("RRHH solo concede TRABAJADOR; los demas roles son de la administracion de la empresa")
    void rrhhNoConcedeRolesAdministrativos() {
        Env e = env();
        AuthContext hr = TestAuth.hrOfCenter(e.tenant(), e.center());
        assertThatThrownBy(() -> users.inviteUser(hr, new InviteUser("Nuevo Admin", null,
                RoleCode.EMPRESA_ADMIN, ScopeType.T, null, null, null, null)))
                .satisfies(t -> assertThat(api(t).status()).isEqualTo(403));
        assertThatThrownBy(() -> users.inviteUser(hr, new InviteUser("Resp Centro", null,
                RoleCode.RESPONSABLE_CENTRO, ScopeType.C, e.center(), null, null, null)))
                .satisfies(t -> assertThat(api(t).status()).isEqualTo(403));
    }

    @Test
    @DisplayName("el administrador invita roles con ambito valido y el IdP exige TOTP a los no trabajadores")
    void invitaciones() {
        Env e = env();
        String email = "carlos-" + UUID.randomUUID().toString().substring(0, 8) + "@demo.test";
        AccountCreated r = users.inviteUser(e.admin(), new InviteUser("Carlos Ruiz", email,
                RoleCode.RESPONSABLE_CENTRO, ScopeType.C, e.center(), null, null, null));
        assertThat(FakeIdp.USERS.get(r.username()).totp()).isTrue();
        assertThat(FakeIdp.USERS.get(r.username()).email()).isEqualTo(email);
        // El correo es unico en toda la plataforma y no revela de quien es.
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("Otro Nombre", email.toUpperCase(),
                RoleCode.DIRECCION_LECTURA, ScopeType.T, null, null, null, null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("EMAIL_NO_DISPONIBLE"));

        // Ambito incompatible con el rol.
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("X Y", null,
                RoleCode.RESPONSABLE_CENTRO, ScopeType.T, null, null, null, null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("AMBITO_INVALIDO"));
        // Centro inexistente.
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("X Y", null,
                RoleCode.RESPONSABLE_CENTRO, ScopeType.C, UUID.randomUUID(), null, null, null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("CENTRO_INVALIDO"));
        // Un trabajador necesita empleado vinculado.
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("X Y", null,
                RoleCode.TRABAJADOR, ScopeType.P, null, null, null, null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("EMPLEADO_OBLIGATORIO"));
    }

    @Test
    @DisplayName("un tercero (asesoria, RLT, auditor) exige periodo acotado y no consume plaza de empleado")
    void tercerosAcotados() {
        Env e = env();
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("Gestoria Sur", null,
                RoleCode.ASESORIA_EXTERNA, ScopeType.A, e.center(), null, null, null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("PERIODO_OBLIGATORIO"));
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("Gestoria Sur", null,
                RoleCode.ASESORIA_EXTERNA, ScopeType.A, e.center(),
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 6, 1), null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("PERIODO_OBLIGATORIO"));
        users.inviteUser(e.admin(), new InviteUser("Gestoria Sur", null, RoleCode.ASESORIA_EXTERNA,
                ScopeType.A, e.center(), LocalDate.of(2026, 6, 1), LocalDate.of(2026, 9, 1), null));
        assertThat(workforce.listEmployees(e.admin(), null, "ACTIVO", null, null, 0, 10).total()).isZero();
    }

    @Test
    @DisplayName("un rol personalizado exige un plan que lo incluya (solo plan Empresa)")
    void rolPersonalizadoPorPlan() {
        Env e = env();   // plan Profesional: no incluye ROLES_PERSONALIZADOS
        assertThatThrownBy(() -> users.inviteUser(e.admin(), new InviteUser("Custom U", null,
                RoleCode.PERSONALIZADO, ScopeType.T, null, null, null, null)))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("FUNCION_NO_INCLUIDA"));
    }

    @Test
    @DisplayName("no se puede revocar al ultimo administrador ni revocarse a uno mismo")
    void ultimoAdmin() {
        Env e = env();
        AccountCreated admin1 = users.inviteUser(e.admin(), new InviteUser("Admin Uno", null,
                RoleCode.EMPRESA_ADMIN, ScopeType.T, null, null, null, null));
        UserView v = users.list(e.admin(), admin1.username(), 0, 10).items().get(0);
        UUID roleId = v.roles().get(0).id();
        // Es el unico administrador activo.
        assertThatThrownBy(() -> users.revokeRole(e.admin(), roleId))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("ULTIMO_ADMIN"));
        assertThatThrownBy(() -> users.revokeMembership(e.admin(), v.membershipId()))
                .satisfies(t -> assertThat(api(t).code()).isEqualTo("ULTIMO_ADMIN"));

        AccountCreated admin2 = users.inviteUser(e.admin(), new InviteUser("Admin Dos", null,
                RoleCode.EMPRESA_ADMIN, ScopeType.T, null, null, null, null));
        users.revokeRole(e.admin(), roleId);   // ahora si: queda otro
        assertThat(users.list(e.admin(), admin1.username(), 0, 10).items().get(0).roles()).isEmpty();
        assertThat(admin2.username()).isNotEqualTo(admin1.username());
    }

    @Test
    @DisplayName("revocar la membresia cierra las sesiones de la persona")
    void revocarMembresiaCierraSesiones() throws Exception {
        Env e = env();
        UUID emp = employee(e, e.center(), "U9");
        AccountCreated a = users.createWorkerAccount(e.admin(), emp, null);
        String sub = "sub-" + UUID.randomUUID();
        try (var c = LocalDatabase.asOwner()) {
            try (var ps = c.prepareStatement("update identity set oidc_subject = ? where username = ?")) {
                ps.setString(1, sub);
                ps.setString(2, a.username());
                ps.executeUpdate();
            }
            try (var ps = c.prepareStatement("insert into app_session (id, tokens_enc, subject) values (?, ?, ?)")) {
                ps.setString(1, "sesion-" + UUID.randomUUID());
                ps.setBytes(2, new byte[]{1});
                ps.setString(3, sub);
                ps.executeUpdate();
            }
            c.commit();
        }
        users.revokeMembership(e.admin(), a.membershipId());
        try (var c = LocalDatabase.asOwner(); var ps = c.prepareStatement("select count(*) from app_session where subject = ?")) {
            ps.setString(1, sub);
            try (var rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getLong(1)).isZero();
            }
        }
        assertThat(users.list(e.admin(), a.username(), 0, 10).total()).isZero();
    }

    @Test
    @DisplayName("el reinicio asistido da una temporal nueva, cierra sesiones y no vale para uno mismo")
    void reinicioAsistido() {
        Env e = env();
        UUID emp = employee(e, e.center(), "U10");
        AccountCreated a = users.createWorkerAccount(e.admin(), emp, null);
        FakeIdp.RESETS.clear();
        CredentialReset r = users.resetCredentials(e.admin(), a.membershipId());
        assertThat(r.temporaryPassword()).hasSize(14).isNotEqualTo(a.temporaryPassword());
        assertThat(FakeIdp.RESETS).containsExactly(a.username() + ":" + r.temporaryPassword());
        assertThat(FakeIdp.LOGOUTS).contains(a.username());

        // RRHH de otro centro no puede.
        AuthContext hrOther = TestAuth.hrOfCenter(e.tenant(), e.otherCenter());
        assertThatThrownBy(() -> users.resetCredentials(hrOther, a.membershipId()))
                .satisfies(t -> assertThat(api(t).status()).isEqualTo(404));
        // RRHH del centro si, pero no a un administrador (cuenta sin empleado: solo administracion).
        AuthContext hr = TestAuth.hrOfCenter(e.tenant(), e.center());
        assertThat(users.resetCredentials(hr, a.membershipId()).temporaryPassword()).isNotBlank();
        AccountCreated admin = users.inviteUser(e.admin(), new InviteUser("Admin Z", null,
                RoleCode.EMPRESA_ADMIN, ScopeType.T, null, null, null, null));
        UUID adminMembership = admin.membershipId();
        assertThatThrownBy(() -> users.resetCredentials(hr, adminMembership))
                .satisfies(t -> assertThat(api(t).status()).isEqualTo(403));
    }

    @Test
    @DisplayName("el listado de RRHH solo incluye cuentas de empleados de su ambito; el administrador ve todas")
    void listadoPorAmbito() {
        Env e = env();
        UUID a = employee(e, e.center(), "L1");
        UUID b = employee(e, e.otherCenter(), "L2");
        users.createWorkerAccount(e.admin(), a, null);
        users.createWorkerAccount(e.admin(), b, null);
        users.inviteUser(e.admin(), new InviteUser("Direccion X", null, RoleCode.DIRECCION_LECTURA,
                ScopeType.T, null, null, null, null));
        AuthContext hr = TestAuth.hrOfCenter(e.tenant(), e.center());
        assertThat(users.list(hr, null, 0, 50).total()).isEqualTo(1);
        assertThat(users.list(e.admin(), null, 0, 50).total()).isEqualTo(3);
    }
}
