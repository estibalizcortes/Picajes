package local.jornada.workforce;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import local.jornada.attendance.AttendanceService;
import local.jornada.attendance.PunchAction;
import local.jornada.attendance.PunchRejectedException;
import local.jornada.attendance.PunchRequest;
import local.jornada.authz.AuthContext;
import local.jornada.common.ApiException;
import local.jornada.common.Page;
import local.jornada.tenancy.LocalDatabase;
import local.jornada.tenancy.LocalDbTestProfile;
import local.jornada.testsupport.TestAuth;
import local.jornada.testsupport.TestData;
import local.jornada.workforce.WorkforceDtos.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Personal, centros y cupos contra PostgreSQL real. Cubre EMP-01…04 y LIC-01…07.
 * El reloj de pruebas esta fijado a 2026-06-15.
 */
@QuarkusTest
@TestProfile(LocalDbTestProfile.class)
@EnabledIf("local.jornada.workforce.WorkforceServiceTest#databaseAvailable")
class WorkforceServiceTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    private static final LocalDate START = LocalDate.of(2026, 6, 1);
    private static volatile UUID actor;

    /** Identidad real que firma los fichajes: punch_event.actor_identity_id tiene FK. */
    private static synchronized UUID actor() {
        if (actor == null) {
            actor = TestData.identity("actor");
        }
        return actor;
    }

    @Inject
    WorkforceService service;

    @Inject
    EmployeeImportService importer;

    @Inject
    AttendanceService attendance;

    private record Env(UUID tenant, UUID center, AuthContext admin) {
    }

    /** Empresa con un centro y una suscripcion ACTIVA del plan dado. */
    private Env env(UUID planVersion) {
        UUID tenant = TestData.tenant("Wf " + UUID.randomUUID().toString().substring(0, 6));
        TestData.activeSubscription(tenant, planVersion);
        UUID center = TestData.center(tenant, "C1");
        return new Env(tenant, center, TestAuth.admin(tenant));
    }

    private EmployeeCreate emp(String code, UUID center) {
        return new EmployeeCreate(code, "Empleado " + code, START, center, null, 2400, "PRESENCIAL");
    }

    // ------------------------------------------------------------------ EMP-01
    @Test
    @DisplayName("EMP-01 · alta valida sin email: periodo, centro y condiciones, y puede fichar")
    void altaValida() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        EmployeeSummary s = service.createEmployee(e.admin(), emp("A001", e.center()));

        assertThat(s.status()).isEqualTo("ACTIVO");
        assertThat(s.centerId()).isEqualTo(e.center());
        assertThat(s.hasAccount()).isFalse();   // sin cuenta web: solo quiosco

        EmployeeDetail d = service.getEmployee(e.admin(), s.id());
        assertThat(d.periods()).hasSize(1);
        assertThat(d.periods().get(0).endDateExcl()).isNull();
        assertThat(d.weeklyMinutes()).isEqualTo(2400);

        var r = attendance.punch(e.tenant(), actor(), null, new PunchRequest(s.id(), e.center(),
                PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB));
        assertThat(r.state().name()).isEqualTo("TRABAJANDO");
    }

    @Test
    @DisplayName("el codigo de empleado es unico por empresa y se valida")
    void codigoUnico() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        service.createEmployee(e.admin(), emp("DUP1", e.center()));
        assertThatThrownBy(() -> service.createEmployee(e.admin(), emp("DUP1", e.center())))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("CODIGO_DUPLICADO"));
        // El mismo codigo en OTRA empresa si es valido.
        Env other = env(TestData.PLAN_PROFESIONAL);
        assertThat(service.createEmployee(other.admin(), emp("DUP1", other.center())).code()).isEqualTo("DUP1");
    }

    // ------------------------------------------------------------------ LIC-01
    @Test
    @DisplayName("LIC-01 · dos altas simultaneas para la ultima plaza: una entra, otra se rechaza, cupo intacto")
    void ultimaPlazaConcurrente() throws Exception {
        Env e = env(TestData.planVersion(3, 2, 2500));
        service.createEmployee(e.admin(), emp("L1", e.center()));
        service.createEmployee(e.admin(), emp("L2", e.center()));   // queda UNA plaza

        Callable<Object> a = () -> attempt(e, "RACE-A");
        Callable<Object> b = () -> attempt(e, "RACE-B");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Object>> res = pool.invokeAll(List.of(a, b));
            long ok = res.stream().filter(f -> get(f) instanceof EmployeeSummary).count();
            long denied = res.stream().filter(f -> get(f) instanceof ApiException x
                    && x.code().equals("CUPO_EMPLEADOS")).count();
            String detalle = res.stream().map(f -> {
                Object o = get(f);
                return o instanceof ApiException x ? x.code() + ":" + x.getMessage()
                        : o instanceof Throwable t ? t.getClass().getSimpleName() + ":" + t.getMessage()
                        : "OK";
            }).toList().toString();
            assertThat(ok).as("resultados %s", detalle).isEqualTo(1);
            assertThat(denied).as("resultados %s", detalle).isEqualTo(1);
            assertThat(service.listEmployees(e.admin(), null, "ACTIVO", null, null, 0, 100).total()).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
    }

    private Object attempt(Env e, String code) {
        try {
            return service.createEmployee(e.admin(), emp(code, e.center()));
        } catch (RuntimeException ex) {
            return ex;
        }
    }

    private static Object get(Future<Object> f) {
        try {
            return f.get();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    // --------------------------------------------------------- EMP-04 / LIC-02
    private static final String HEADER = "codigo,nombre,fecha_alta,centro,equipo,horas_semana\n";

    @Test
    @DisplayName("EMP-04 · una fila erronea impide guardar el lote entero y los errores son claros")
    void importConFilaErronea() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        String csv = HEADER
                + "I1,Ana Lopez,2026-06-01,C1,,40\n"
                + "I2,Luis Perez,31/02/2026,C1,,40\n"          // fecha imposible
                + "I3,Marta Gil,2026-06-01,NOEXISTE,,40\n"      // centro desconocido
                + "I4,Pepe Ruiz,2026-06-01,C1,,abc\n";          // horas invalidas
        ImportPreview p = importer.preview(e.admin(), csv);
        assertThat(p.valid()).isFalse();
        assertThat(p.errors()).extracting(x -> x.row() + ":" + x.field() + ":" + x.code())
                .containsExactlyInAnyOrder("3:fecha_alta:FECHA_INVALIDA", "4:centro:CENTRO_DESCONOCIDO",
                        "5:horas_semana:HORAS_INVALIDAS");

        assertThatThrownBy(() -> importer.confirm(e.admin(), csv))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("IMPORTACION_INVALIDA"));
        // Nada se guardo, ni siquiera la fila 2 que era valida.
        assertThat(service.listEmployees(e.admin(), null, null, null, null, 0, 100).total()).isZero();
    }

    @Test
    @DisplayName("LIC-02 · un CSV que supera el cupo se rechaza entero, sin altas parciales")
    void importSuperaCupo() {
        Env e = env(TestData.planVersion(3, 1, 2500));
        service.createEmployee(e.admin(), emp("P1", e.center()));
        String csv = HEADER
                + "Q1,Uno,2026-06-01,C1,,40\nQ2,Dos,2026-06-01,C1,,40\nQ3,Tres,2026-06-01,C1,,40\n";   // 1+3 > 3
        ImportPreview p = importer.preview(e.admin(), csv);
        assertThat(p.exceedsQuota()).isTrue();
        assertThat(p.valid()).isFalse();
        assertThatThrownBy(() -> importer.confirm(e.admin(), csv))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("CUPO_EMPLEADOS"));
        assertThat(service.listEmployees(e.admin(), null, null, null, null, 0, 100).total()).isEqualTo(1);
    }

    @Test
    @DisplayName("una importacion valida crea todas las filas (separador ; y decimales con coma)")
    void importValida() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        String csv = "Codigo;Nombre;Fecha alta;Centro;Equipo;Horas semana\n"
                + "V1;\"Garcia, Ana\";01/06/2026;C1;;37,5\nV2;Luis;2026-06-02;C1;;40\n";
        ImportResult r = importer.confirm(e.admin(), csv);
        assertThat(r.created()).isEqualTo(2);
        EmployeeDetail d = service.getEmployee(e.admin(),
                service.listEmployees(e.admin(), "V1", null, null, null, 0, 10).items().get(0).id());
        assertThat(d.summary().displayName()).isEqualTo("Garcia, Ana");
        assertThat(d.weeklyMinutes()).isEqualTo(2250);   // 37,5 h exactas, sin flotantes
    }

    @Test
    @DisplayName("los codigos repetidos en el fichero y los ya existentes se detectan")
    void importDuplicados() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        service.createEmployee(e.admin(), emp("X1", e.center()));
        ImportPreview p = importer.preview(e.admin(), HEADER
                + "X1,Existe,2026-06-01,C1,,40\nN1,Nuevo,2026-06-01,C1,,40\nn1,Repetido,2026-06-01,C1,,40\n");
        assertThat(p.errors()).extracting(x -> x.row() + ":" + x.code())
                .containsExactlyInAnyOrder("2:CODIGO_EXISTE", "4:CODIGO_REPETIDO_EN_FICHERO");
    }

    // ------------------------------------------------------------------ LIC-03
    @Test
    @DisplayName("LIC-03 · downgrade con exceso: no hay altas nuevas, pero nadie se da de baja ni deja de fichar")
    void downgradeConExceso() {
        UUID tenant = TestData.tenant("Downgrade");
        UUID center = TestData.center(tenant, "C1");
        UUID big = TestData.planVersion(10, 2, 6000);
        TestData.activeSubscription(tenant, big);
        AuthContext admin = TestAuth.admin(tenant);
        List<UUID> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(service.createEmployee(admin, emp("D" + i, center)).id());
        }
        // Se baja el plan a 3 empleados: hay 5 activos (exceso de 2).
        TestData.asPlatform(c -> {
            try (var ps = c.prepareStatement("update subscription set plan_version_id = ?::uuid where tenant_id = ?::uuid")) {
                ps.setString(1, TestData.planVersion(3, 1, 2500).toString());
                ps.setString(2, tenant.toString());
                ps.executeUpdate();
            }
        });

        assertThatThrownBy(() -> service.createEmployee(admin, emp("D-NEW", center)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("CUPO_EMPLEADOS"));
        assertThat(service.listEmployees(admin, null, "ACTIVO", null, null, 0, 100).total()).isEqualTo(5);
        // Todos los existentes siguen pudiendo fichar.
        for (UUID id : ids) {
            assertThat(attendance.punch(tenant, actor(), null, new PunchRequest(id, center,
                    PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB)).state().name())
                    .isEqualTo("TRABAJANDO");
        }
    }

    // ------------------------------------------------------------------ LIC-05
    @Test
    @DisplayName("LIC-05 · RESTRICTED: no hay altas ni centros nuevos, pero se ficha")
    void restricted() {
        UUID tenant = TestData.tenant("Restricted");
        UUID center = TestData.center(tenant, "C1");
        TestData.subscription(tenant, TestData.PLAN_PROFESIONAL, "RESTRICTED", null,
                LocalDate.of(2026, 1, 31), null, null, false);
        AuthContext admin = TestAuth.admin(tenant);

        assertThatThrownBy(() -> service.createEmployee(admin, emp("R1", center)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("ALTAS_BLOQUEADAS"));
        assertThatThrownBy(() -> service.createCenter(admin, new CenterCreate("C2", "Otro", "Europe/Madrid")))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("ALTAS_BLOQUEADAS"));
    }

    @Test
    @DisplayName("LIC-05/06 · un empleado de una empresa RESTRICTED o con cancelacion sin entrega SIGUE fichando")
    void seguirFichandoSinPago() {
        for (String status : List.of("RESTRICTED", "GRACE")) {
            UUID tenant = TestData.tenant("Ficha " + status);
            UUID center = TestData.center(tenant, "C1");
            UUID emp = TestData.employee(tenant, center, "F1");
            TestData.subscription(tenant, TestData.PLAN_PROFESIONAL, status, null,
                    LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 15), null, false);
            var r = attendance.punch(tenant, actor(), null, new PunchRequest(emp, center,
                    PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB));
            assertThat(r.state().name()).isEqualTo("TRABAJANDO");
        }
        UUID tenant = TestData.tenant("Cancelada sin entrega");
        UUID center = TestData.center(tenant, "C1");
        UUID emp = TestData.employee(tenant, center, "F1");
        TestData.subscription(tenant, TestData.PLAN_PROFESIONAL, "CANCELLED", null, null, null,
                LocalDate.of(2026, 3, 1), false);   // fecha cumplida pero SIN entrega confirmada
        assertThat(attendance.punch(tenant, actor(), null, new PunchRequest(emp, center,
                PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB)).state().name())
                .isEqualTo("TRABAJANDO");
    }

    @Test
    @DisplayName("solo una cancelacion con entrega confirmada y fecha cumplida cierra el fichaje")
    void cierreRealBloqueaFichar() {
        UUID tenant = TestData.tenant("Cerrada");
        UUID center = TestData.center(tenant, "C1");
        UUID emp = TestData.employee(tenant, center, "F1");
        TestData.subscription(tenant, TestData.PLAN_PROFESIONAL, "CANCELLED", null, null, null,
                LocalDate.of(2026, 3, 1), true);
        assertThatThrownBy(() -> attendance.punch(tenant, actor(), null, new PunchRequest(emp,
                center, PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("SERVICIO_CERRADO"));
    }

    // ------------------------------------------------------------------ LIC-07
    @Test
    @DisplayName("LIC-07 · una version nueva de plan no altera el acuerdo de quien ya contrato la anterior")
    void cambioDePrecioConservaAcuerdo() {
        UUID old = TestData.planVersion(2, 1, 2500);
        UUID repriced = TestData.planVersion(50, 3, 9900);   // el owner sube precio y cupos para NUEVOS clientes
        Env existing = env(old);
        service.createEmployee(existing.admin(), emp("O1", existing.center()));
        service.createEmployee(existing.admin(), emp("O2", existing.center()));
        // El cliente antiguo conserva SU cupo de 2, no el nuevo de 50.
        assertThatThrownBy(() -> service.createEmployee(existing.admin(), emp("O3", existing.center())))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("CUPO_EMPLEADOS"));
        Env fresh = env(repriced);
        for (int i = 0; i < 5; i++) {
            service.createEmployee(fresh.admin(), emp("N" + i, fresh.center()));
        }
        assertThat(service.listEmployees(fresh.admin(), null, "ACTIVO", null, null, 0, 100).total()).isEqualTo(5);
    }

    // ------------------------------------------------------------- EMP-02 / 03
    @Test
    @DisplayName("EMP-02 · la baja finaliza el periodo, cierra asignaciones y no borra eventos; ya no ficha")
    void baja() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        UUID id = service.createEmployee(e.admin(), emp("B1", e.center())).id();
        attendance.punch(e.tenant(), actor(), null, new PunchRequest(id, e.center(),
                PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB));

        // Con la jornada abierta no se puede dar de baja.
        assertThatThrownBy(() -> service.terminate(e.admin(), id, new Terminate(LocalDate.of(2026, 6, 15), "fin de contrato")))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("JORNADA_ABIERTA"));
        attendance.punch(e.tenant(), actor(), null, new PunchRequest(id, e.center(),
                PunchAction.SALIDA, UUID.randomUUID(), PunchRequest.PunchSource.WEB));

        EmployeeSummary s = service.terminate(e.admin(), id, new Terminate(LocalDate.of(2026, 6, 15), "fin de contrato"));
        assertThat(s.status()).isEqualTo("BAJA");
        EmployeeDetail d = service.getEmployee(e.admin(), id);
        assertThat(d.periods().get(0).endDateExcl()).isEqualTo(LocalDate.of(2026, 6, 16));   // ultimo dia INCLUIDO

        assertThatThrownBy(() -> attendance.punch(e.tenant(), actor(), null, new PunchRequest(id,
                e.center(), PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB)))
                .isInstanceOf(PunchRejectedException.class);
        assertThatThrownBy(() -> service.terminate(e.admin(), id, new Terminate(LocalDate.of(2026, 6, 15), "otra vez")))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("YA_DE_BAJA"));
        // Los eventos originales se conservan.
        assertThat(countEvents(e.tenant(), id)).isEqualTo(2);
    }

    @Test
    @DisplayName("EMP-03 · la recontratacion abre un periodo NUEVO del mismo empleado y conserva el historico")
    void recontratacion() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        UUID id = service.createEmployee(e.admin(), emp("RH1", e.center())).id();
        service.terminate(e.admin(), id, new Terminate(LocalDate.of(2026, 6, 10), "fin de contrato"));

        // Crear de nuevo con el mismo codigo NO duplica: indica la via correcta.
        assertThatThrownBy(() -> service.createEmployee(e.admin(), emp("RH1", e.center())))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("EMPLEADO_EN_BAJA"));
        // No puede empezar antes de la baja anterior.
        assertThatThrownBy(() -> service.rehire(e.admin(), id, new Rehire(LocalDate.of(2026, 6, 5), e.center(), null, 2400)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("FECHA_SOLAPADA"));

        EmployeeSummary s = service.rehire(e.admin(), id, new Rehire(LocalDate.of(2026, 6, 15), e.center(), null, 2000));
        assertThat(s.id()).isEqualTo(id);             // el MISMO empleado
        assertThat(s.status()).isEqualTo("ACTIVO");
        EmployeeDetail d = service.getEmployee(e.admin(), id);
        assertThat(d.periods()).hasSize(2);
        assertThat(d.periods().get(1).endDateExcl()).isEqualTo(LocalDate.of(2026, 6, 11));   // periodo anterior intacto
        assertThat(service.listEmployees(e.admin(), "RH1", null, null, null, 0, 10).total()).isEqualTo(1);
        assertThat(attendance.punch(e.tenant(), actor(), null, new PunchRequest(id, e.center(),
                PunchAction.ENTRADA, UUID.randomUUID(), PunchRequest.PunchSource.WEB)).state().name())
                .isEqualTo("TRABAJANDO");
        assertThatThrownBy(() -> service.rehire(e.admin(), id, new Rehire(LocalDate.of(2026, 7, 1), e.center(), null, 2000)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("NO_ESTA_DE_BAJA"));
    }

    private long countEvents(UUID tenant, UUID employee) {
        try (var c = LocalDatabase.asOwner()) {
            try (var ps = c.prepareStatement("select set_config('app.current_tenant', ?, true)")) {
                ps.setString(1, tenant.toString());
                ps.execute();
            }
            try (var ps = c.prepareStatement("select count(*) from punch_event where employee_id = ?::uuid")) {
                ps.setString(1, employee.toString());
                try (var rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getLong(1);
                }
            }
        } catch (java.sql.SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    // ----------------------------------------------------------------- ambito
    @Test
    @DisplayName("TEN-08 · RRHH de un centro solo ve y gestiona su centro; el administrador ve todo")
    void ambitoPorCentro() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        UUID c2 = service.createCenter(e.admin(), new CenterCreate("C2", "Segundo", "Europe/Madrid")).id();
        UUID a = service.createEmployee(e.admin(), emp("S1", e.center())).id();
        UUID b = service.createEmployee(e.admin(), emp("S2", c2)).id();
        AuthContext hr = TestAuth.hrOfCenter(e.tenant(), e.center());

        Page<EmployeeSummary> visible = service.listEmployees(hr, null, null, null, null, 0, 100);
        assertThat(visible.items()).extracting(EmployeeSummary::code).containsExactly("S1");
        assertThat(visible.total()).isEqualTo(1);   // el total tambien se calcula DENTRO del ambito
        assertThat(service.listEmployees(e.admin(), null, null, null, null, 0, 100).total()).isEqualTo(2);

        service.getEmployee(hr, a);
        assertThatThrownBy(() -> service.getEmployee(hr, b))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.status()).isEqualTo(404));
        assertThatThrownBy(() -> service.createEmployee(hr, emp("S3", c2)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.status()).isEqualTo(404));
        assertThat(service.createEmployee(hr, emp("S3", e.center())).code()).isEqualTo("S3");
        assertThatThrownBy(() -> service.createCenter(hr, new CenterCreate("C9", "No", "Europe/Madrid")))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.status()).isEqualTo(403));
    }

    @Test
    @DisplayName("un trabajador solo se ve a si mismo en el directorio")
    void trabajadorSoloSi() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        UUID a = service.createEmployee(e.admin(), emp("W1", e.center())).id();
        service.createEmployee(e.admin(), emp("W2", e.center()));
        AuthContext worker = TestAuth.worker(e.tenant(), a);
        assertThat(service.listEmployees(worker, null, null, null, null, 0, 100).items())
                .extracting(EmployeeSummary::code).containsExactly("W1");
        assertThat(service.getEmployee(worker, a).summary().code()).isEqualTo("W1");
    }

    @Test
    @DisplayName("§6.3 · los centros con personal no se archivan; los vacios si; el codigo no se repite")
    void centros() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        service.createEmployee(e.admin(), emp("CE1", e.center()));
        assertThatThrownBy(() -> service.archiveCenter(e.admin(), e.center()))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("CENTRO_CON_PERSONAL"));
        UUID c2 = service.createCenter(e.admin(), new CenterCreate("C2", "Vacio", "Atlantic/Canary")).id();
        assertThat(service.archiveCenter(e.admin(), c2).status()).isEqualTo("ARCHIVADO");
        assertThatThrownBy(() -> service.createCenter(e.admin(), new CenterCreate("C1", "Dup", "Europe/Madrid")))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("CENTRO_DUPLICADO"));
        assertThatThrownBy(() -> service.createCenter(e.admin(), new CenterCreate("C3", "Mala zona", "Marte/Olimpo")))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("ZONA_INVALIDA"));
    }

    @Test
    @DisplayName("el traslado conserva el historico por intervalos y el responsable anterior no ve el futuro")
    void traslado() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        UUID c2 = service.createCenter(e.admin(), new CenterCreate("C2", "Segundo", "Europe/Madrid")).id();
        UUID id = service.createEmployee(e.admin(), emp("T1", e.center())).id();
        service.transfer(e.admin(), id, new Transfer(c2, null, LocalDate.of(2026, 6, 15), "cambio de turno"));
        assertThat(service.getEmployee(e.admin(), id).summary().centerId()).isEqualTo(c2);
        AuthContext hrOld = TestAuth.hrOfCenter(e.tenant(), e.center());
        assertThat(service.listEmployees(hrOld, null, null, null, null, 0, 100).total()).isZero();
        assertThat(service.listEmployees(TestAuth.hrOfCenter(e.tenant(), c2), null, null, null, null, 0, 100).total()).isEqualTo(1);
        assertThatThrownBy(() -> service.transfer(hrOld, id, new Transfer(e.center(), null, LocalDate.of(2026, 6, 16), "intento")))
                .isInstanceOf(ApiException.class);   // ya no es de su centro
    }

    @Test
    @DisplayName("paginacion acotada a 100 y el filtro de texto trata % y _ como literales")
    void paginacionYBusqueda() {
        Env e = env(TestData.PLAN_PROFESIONAL);
        for (int i = 0; i < 4; i++) {
            service.createEmployee(e.admin(), emp("PG" + i, e.center()));
        }
        Page<EmployeeSummary> p = service.listEmployees(e.admin(), null, null, null, null, 0, 5000);
        assertThat(p.size()).isEqualTo(100);
        assertThat(service.listEmployees(e.admin(), null, null, null, null, 0, 2).items()).hasSize(2);
        assertThat(service.listEmployees(e.admin(), "%", null, null, null, 0, 10).total()).isZero();
        assertThat(service.listEmployees(e.admin(), "_", null, null, null, 0, 10).total()).isZero();
        assertThat(service.listEmployees(e.admin(), "pg1", null, null, null, 0, 10).total()).isEqualTo(1);
    }
}
