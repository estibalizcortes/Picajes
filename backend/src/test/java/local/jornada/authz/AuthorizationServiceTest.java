package local.jornada.authz;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas parametrizadas de la matriz RBAC: TODAS las acciones x TODOS los
 * roles, comprobando tanto la respuesta permitida como la denegada. No basta
 * con ocultar botones (spec §13).
 */
class AuthorizationServiceTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID IDENTITY = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID OTHER_EMPLOYEE = UUID.randomUUID();
    private static final UUID CENTER = UUID.randomUUID();
    private static final UUID OTHER_CENTER = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.parse("2026-06-15");

    private final AuthorizationService service = new AuthorizationService();

    // ------------------------------------------------------------- utilidades

    private AuthContext ctx(RoleCode role, ScopeType scope, UUID scopeId,
                            Set<AuthContext.Delegation> delegations, boolean stepUp) {
        return new AuthContext(TENANT, IDENTITY, EMPLOYEE, true,
                Set.of(new RoleAssignment(role, scope, scopeId)),
                delegations, Set.of(), Set.of(CENTER),
                TODAY.minusMonths(1), TODAY.plusMonths(1), stepUp);
    }

    private ScopeType realScope(RoleCode role) {
        return switch (role) {
            case EMPRESA_ADMIN -> ScopeType.T;
            case RRHH, PLANIFICADOR, DIRECCION_LECTURA -> ScopeType.C;
            case RESPONSABLE_CENTRO -> ScopeType.C;
            case SUPERVISOR -> ScopeType.E;
            case TRABAJADOR -> ScopeType.P;
            case ASESORIA_EXTERNA, RLT, AUDITOR_INSPECCION -> ScopeType.A;
            case PERSONALIZADO -> ScopeType.T;
        };
    }

    private UUID realScopeId(RoleCode role) {
        return switch (realScope(role)) {
            case C, A -> CENTER;
            case E -> TEAM;
            default -> null;
        };
    }

    /** Objetivo que pertenece al centro y equipo del usuario, y es el propio empleado. */
    private Target reachableTarget() {
        return new Target(EMPLOYEE, Set.of(CENTER), Set.of(TEAM), TODAY);
    }

    static Stream<Arguments> todasLasCeldas() {
        return Stream.of(RoleCode.values())
                .flatMap(role -> Stream.of(Permission.values())
                        .map(permission -> Arguments.of(role, permission)));
    }

    // --------------------------------------------------------------- la matriz

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("todasLasCeldas")
    @DisplayName("cada celda de la matriz coincide con la decision del servicio")
    void celdaPorCelda(RoleCode role, Permission permission) {
        var grant = RolePermissionMatrix.grantFor(role, permission);
        Set<AuthContext.Delegation> delegations = grant
                .filter(Grant::requiresDelegation)
                .map(g -> Set.of(new AuthContext.Delegation(permission, realScope(role), realScopeId(role))))
                .orElse(Set.of());
        boolean stepUp = grant.map(Grant::requiresStepUp).orElse(false);

        AuthContext ctx = ctx(role, realScope(role), realScopeId(role), delegations, stepUp);
        Decision decision = service.authorize(ctx, permission, reachableTarget());

        boolean esperado = grant.isPresent()
                // Las aprobaciones sobre uno mismo estan prohibidas siempre.
                && !(permission == Permission.CORRECTION_APPROVE
                     || permission == Permission.LEAVE_APPROVE);
        assertThat(decision.allowed())
                .as("%s / %s", role, permission.code())
                .isEqualTo(esperado);
    }

    @ParameterizedTest
    @EnumSource(RoleCode.class)
    @DisplayName("editar el evento original esta denegado para todos los roles")
    void nadieEditaElOriginal(RoleCode role) {
        AuthContext ctx = ctx(role, realScope(role), realScopeId(role), Set.of(), true);
        assertThat(service.authorize(ctx, Permission.PUNCH_EDIT_ORIGINAL, reachableTarget())
                .allowed()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = Permission.class, names = {"CORRECTION_APPROVE", "LEAVE_APPROVE"})
    @DisplayName("COR-02 · autoaprobacion denegada aunque el rol tenga el permiso")
    void autoaprobacionDenegada(Permission permission) {
        AuthContext admin = ctx(RoleCode.EMPRESA_ADMIN, ScopeType.T, null, Set.of(), true);
        assertThat(service.authorize(admin, permission, Target.self(EMPLOYEE, TODAY)).allowed())
                .isFalse();
    }

    @Test
    @DisplayName("el administrador si aprueba la correccion de otra persona")
    void adminApruebaAjena() {
        AuthContext admin = ctx(RoleCode.EMPRESA_ADMIN, ScopeType.T, null, Set.of(), true);
        Target ajeno = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(TEAM), TODAY);
        assertThat(service.authorize(admin, Permission.CORRECTION_APPROVE, ajeno).allowed()).isTrue();
    }

    @Test
    @DisplayName("TEN-08 · responsable no accede a un centro que no tiene asignado")
    void responsableNoAccedeAOtroCentro() {
        AuthContext resp = ctx(RoleCode.RESPONSABLE_CENTRO, ScopeType.C, CENTER, Set.of(), false);
        Target enOtroCentro = new Target(OTHER_EMPLOYEE, Set.of(OTHER_CENTER), Set.of(), TODAY);
        assertThat(service.authorize(resp, Permission.ATTENDANCE_READ, enOtroCentro).allowed())
                .isFalse();
    }

    @Test
    @DisplayName("§5 · la pertenencia se evalua en la fecha del registro, no en la actual")
    void pertenenciaHistorica() {
        AuthContext resp = ctx(RoleCode.RESPONSABLE_CENTRO, ScopeType.C, CENTER, Set.of(), false);
        // Cuando ocurrio el registro el empleado SI estaba en ese centro.
        Target entonces = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(), TODAY.minusYears(1));
        assertThat(service.authorize(resp, Permission.ATTENDANCE_READ, entonces).allowed()).isTrue();
        // Tras el traslado, ya no.
        Target ahora = new Target(OTHER_EMPLOYEE, Set.of(OTHER_CENTER), Set.of(), TODAY);
        assertThat(service.authorize(resp, Permission.ATTENDANCE_READ, ahora).allowed()).isFalse();
    }

    @Test
    @DisplayName("§5 · sin asignacion, el ambito ASSIGNED de RRHH deniega")
    void rrhhSinAsignacionDeniega() {
        AuthContext rrhh = new AuthContext(TENANT, IDENTITY, EMPLOYEE, true,
                Set.of(new RoleAssignment(RoleCode.RRHH, ScopeType.C, null)),
                Set.of(), Set.of(), Set.of(), null, null, false);
        assertThat(service.authorize(rrhh, Permission.ATTENDANCE_READ, reachableTarget()).allowed())
                .isFalse();
    }

    @Test
    @DisplayName("§5 · el asterisco exige delegacion: sin ella, denegado")
    void sinDelegacionDenegado() {
        AuthContext resp = ctx(RoleCode.RESPONSABLE_CENTRO, ScopeType.C, CENTER, Set.of(), false);
        Target ajeno = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(), TODAY);
        assertThat(service.authorize(resp, Permission.CORRECTION_APPROVE, ajeno).allowed()).isFalse();

        AuthContext delegado = ctx(RoleCode.RESPONSABLE_CENTRO, ScopeType.C, CENTER,
                Set.of(new AuthContext.Delegation(Permission.CORRECTION_APPROVE, ScopeType.C, CENTER)),
                false);
        assertThat(service.authorize(delegado, Permission.CORRECTION_APPROVE, ajeno).allowed()).isTrue();
    }

    @Test
    @DisplayName("§5 · el trabajador no ve el directorio de otras personas")
    void trabajadorSoloSusDatos() {
        AuthContext trab = ctx(RoleCode.TRABAJADOR, ScopeType.P, null, Set.of(), false);
        Target ajeno = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(TEAM), TODAY);
        assertThat(service.authorize(trab, Permission.DIRECTORY_READ, ajeno).allowed()).isFalse();
        assertThat(service.authorize(trab, Permission.ATTENDANCE_READ, Target.self(EMPLOYEE, TODAY))
                .allowed()).isTrue();
    }

    @Test
    @DisplayName("§5 · fichar exige empleado vinculado y activo")
    void ficharExigeEmpleadoActivo() {
        AuthContext sinEmpleado = new AuthContext(TENANT, IDENTITY, null, false,
                Set.of(new RoleAssignment(RoleCode.EMPRESA_ADMIN, ScopeType.T, null)),
                Set.of(), Set.of(), Set.of(), null, null, false);
        assertThat(service.authorize(sinEmpleado, Permission.ATTENDANCE_PUNCH,
                Target.tenantWide(TODAY)).allowed()).isFalse();

        AuthContext deBaja = new AuthContext(TENANT, IDENTITY, EMPLOYEE, false,
                Set.of(new RoleAssignment(RoleCode.TRABAJADOR, ScopeType.P, null)),
                Set.of(), Set.of(), Set.of(), null, null, false);
        assertThat(service.authorize(deBaja, Permission.ATTENDANCE_PUNCH,
                Target.self(EMPLOYEE, TODAY)).allowed()).isFalse();
    }

    @Test
    @DisplayName("§5 · el reset del PIN propio exige reautenticacion reforzada")
    void resetPinPropioExigeStepUp() {
        AuthContext sinStepUp = ctx(RoleCode.TRABAJADOR, ScopeType.P, null, Set.of(), false);
        assertThat(service.authorize(sinStepUp, Permission.PIN_RESET, Target.self(EMPLOYEE, TODAY))
                .allowed()).isFalse();

        AuthContext conStepUp = ctx(RoleCode.TRABAJADOR, ScopeType.P, null, Set.of(), true);
        assertThat(service.authorize(conStepUp, Permission.PIN_RESET, Target.self(EMPLOYEE, TODAY))
                .allowed()).isTrue();
    }

    @Test
    @DisplayName("§5 · la asesoria solo accede dentro del periodo y centros autorizados")
    void asesoriaAcotada() {
        AuthContext asesoria = ctx(RoleCode.ASESORIA_EXTERNA, ScopeType.A, CENTER, Set.of(), false);
        Target dentro = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(), TODAY);
        assertThat(service.authorize(asesoria, Permission.REPORT_EXPORT_LEGAL, dentro).allowed())
                .isTrue();

        Target fueraDeFecha = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(), TODAY.plusYears(2));
        assertThat(service.authorize(asesoria, Permission.REPORT_EXPORT_LEGAL, fueraDeFecha)
                .allowed()).isFalse();

        Target otroCentro = new Target(OTHER_EMPLOYEE, Set.of(OTHER_CENTER), Set.of(), TODAY);
        assertThat(service.authorize(asesoria, Permission.REPORT_EXPORT_LEGAL, otroCentro)
                .allowed()).isFalse();
        // No puede mutar nada.
        assertThat(service.authorize(asesoria, Permission.CORRECTION_REQUEST, dentro).allowed())
                .isFalse();
    }

    @Test
    @DisplayName("§6.5 · direccion solo ve agregados, nunca fichajes individuales")
    void direccionSoloAgregados() {
        AuthContext dir = ctx(RoleCode.DIRECCION_LECTURA, ScopeType.C, CENTER, Set.of(), false);
        Target enSuCentro = new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(), TODAY);
        assertThat(service.authorize(dir, Permission.STATS_READ, enSuCentro).allowed()).isTrue();
        assertThat(service.authorize(dir, Permission.ATTENDANCE_READ, enSuCentro).allowed()).isFalse();
        assertThat(service.authorize(dir, Permission.REPORT_EXPORT_LEGAL, enSuCentro).allowed())
                .isFalse();
    }

    @Test
    @DisplayName("§5 · un rol personalizado no obtiene permisos reservados")
    void rolPersonalizadoNoObtieneReservados() {
        AuthContext custom = new AuthContext(TENANT, IDENTITY, EMPLOYEE, true,
                Set.of(new RoleAssignment(RoleCode.PERSONALIZADO, ScopeType.T, null)),
                Set.of(), Set.of(Permission.PUNCH_EDIT_ORIGINAL, Permission.ATTENDANCE_READ),
                Set.of(), null, null, false);
        assertThat(service.authorize(custom, Permission.PUNCH_EDIT_ORIGINAL, reachableTarget())
                .allowed()).isFalse();
        assertThat(service.authorize(custom, Permission.ATTENDANCE_READ, reachableTarget())
                .allowed()).isTrue();
    }

    @Test
    @DisplayName("§5 · un permiso no puede ejercerse en un ambito superior al asignado")
    void ambitoNoSeAmplia() {
        // Supervisor con ambito de equipo no alcanza a todo el centro.
        AuthContext sup = ctx(RoleCode.SUPERVISOR, ScopeType.E, TEAM, Set.of(), false);
        Target otroEquipoMismoCentro =
                new Target(OTHER_EMPLOYEE, Set.of(CENTER), Set.of(UUID.randomUUID()), TODAY);
        assertThat(service.authorize(sup, Permission.ATTENDANCE_READ, otroEquipoMismoCentro)
                .allowed()).isFalse();
    }

    @Test
    @DisplayName("la matriz no concede permisos a los roles de plataforma")
    void plataformaFueraDeLaMatrizLaboral() {
        for (Permission p : Permission.values()) {
            assertThat(RolePermissionMatrix.permissionsOf(RoleCode.PERSONALIZADO)).doesNotContainKey(p);
        }
        assertThat(List.of(RoleCode.values())).doesNotContain((RoleCode) null);
    }
}
