package local.jornada.attendance;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import local.jornada.tenancy.LocalDatabase;
import local.jornada.tenancy.LocalDbTestProfile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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
 * Comando de fichaje contra PostgreSQL real. Cubre ATT-01 a ATT-08 y ATT-14 de
 * la tabla de aceptacion, incluida la carrera de dos claves simultaneas.
 */
@QuarkusTest
@TestProfile(LocalDbTestProfile.class)
@EnabledIf("local.jornada.attendance.AttendanceServiceTest#databaseAvailable")
class AttendanceServiceTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID IDENTITY = UUID.randomUUID();
    private static final UUID CENTER = UUID.randomUUID();
    private static final UUID OTHER_CENTER = UUID.randomUUID();
    private static final LocalDate HIRED = LocalDate.parse("2026-01-01");

    @Inject
    AttendanceService service;

    @BeforeAll
    static void seedTenant() throws SQLException {
        try (Connection c = LocalDatabase.asOwner()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "insert into identity (id, username) values (?,?)")) {
                ps.setObject(1, IDENTITY);
                ps.setString(2, "actor-" + IDENTITY.toString().substring(0, 8));
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "insert into tenant (id, legal_name, commercial_name) values (?,?,?)")) {
                ps.setObject(1, TENANT);
                ps.setString(2, "Fabrica de prueba SL");
                ps.setString(3, "Fabrica de prueba");
                ps.executeUpdate();
            }
            setTenant(c, TENANT);
            insertCenter(c, CENTER, "C1");
            insertCenter(c, OTHER_CENTER, "C2");
            c.commit();
        }
    }

    /** Empleado nuevo por prueba: evita que un caso contamine a otro. */
    private UUID newEmployee(UUID centerId, boolean activeEmployment) throws SQLException {
        UUID id = UUID.randomUUID();
        try (Connection c = LocalDatabase.asOwner()) {
            setTenant(c, TENANT);
            try (PreparedStatement ps = c.prepareStatement(
                    "insert into employee (tenant_id, id, employee_code, display_name)"
                            + " values (?,?,?,?)")) {
                ps.setObject(1, TENANT);
                ps.setObject(2, id);
                ps.setString(3, "E-" + id.toString().substring(0, 8));
                ps.setString(4, "Empleado de prueba");
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "insert into employment_period (tenant_id, id, employee_id, start_date,"
                            + " end_date_excl) values (?,?,?,?,?)")) {
                ps.setObject(1, TENANT);
                ps.setObject(2, UUID.randomUUID());
                ps.setObject(3, id);
                ps.setObject(4, HIRED);
                ps.setObject(5, activeEmployment ? null : LocalDate.parse("2026-02-01"));
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "insert into center_assignment (tenant_id, id, employee_id, center_id,"
                            + " from_date) values (?,?,?,?,?)")) {
                ps.setObject(1, TENANT);
                ps.setObject(2, UUID.randomUUID());
                ps.setObject(3, id);
                ps.setObject(4, centerId);
                ps.setObject(5, HIRED);
                ps.executeUpdate();
            }
            c.commit();
        }
        return id;
    }

    private PunchRequest req(UUID employeeId, UUID centerId, PunchAction action, UUID key) {
        return new PunchRequest(employeeId, centerId, action, key, PunchRequest.PunchSource.WEB);
    }

    private PunchResponse punch(UUID employeeId, UUID centerId, PunchAction action) {
        return service.punch(TENANT, IDENTITY, null,
                req(employeeId, centerId, action, UUID.randomUUID()));
    }

    // ---------------------------------------------------------------- casos

    @Test
    @DisplayName("ATT-01 · entrada valida deja TRABAJANDO con sello de servidor")
    void entradaValida() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        PunchResponse r = punch(employee, CENTER, PunchAction.ENTRADA);

        assertThat(r.state()).isEqualTo(AttendanceState.TRABAJANDO);
        assertThat(r.occurredAt()).isEqualTo(TestClock.NOW);   // hora del servidor
        assertThat(r.centerTz()).isEqualTo("Europe/Madrid");
        assertThat(r.reference()).startsWith("JL-");
        assertThat(r.version()).isEqualTo(1L);
        assertThat(eventCount(employee)).isEqualTo(1L);
        assertThat(outboxCount(r.eventId())).isEqualTo(1L);
        assertThat(auditCount(r.eventId())).isEqualTo(1L);
    }

    @Test
    @DisplayName("ATT-02 · pausa y retorno recorren los estados correctos")
    void pausaYRetorno() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        punch(employee, CENTER, PunchAction.ENTRADA);
        assertThat(punch(employee, CENTER, PunchAction.INICIO_PAUSA).state())
                .isEqualTo(AttendanceState.PAUSA);
        assertThat(punch(employee, CENTER, PunchAction.FIN_PAUSA).state())
                .isEqualTo(AttendanceState.TRABAJANDO);
        assertThat(punch(employee, CENTER, PunchAction.SALIDA).state())
                .isEqualTo(AttendanceState.FUERA);
        assertThat(eventCount(employee)).isEqualTo(4L);
    }

    @Test
    @DisplayName("ATT-03 · salida desde pausa cierra sin crear un FIN_PAUSA ficticio")
    void salidaDesdePausa() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        punch(employee, CENTER, PunchAction.ENTRADA);
        punch(employee, CENTER, PunchAction.INICIO_PAUSA);
        punch(employee, CENTER, PunchAction.SALIDA);

        assertThat(actions(employee)).containsExactly("ENTRADA", "INICIO_PAUSA", "SALIDA");
    }

    @Test
    @DisplayName("ATT-04 · segunda entrada consecutiva da conflicto con el estado actual")
    void entradaDobleSecuencial() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        punch(employee, CENTER, PunchAction.ENTRADA);

        assertThatThrownBy(() -> punch(employee, CENTER, PunchAction.ENTRADA))
                .isInstanceOf(AttendanceConflictException.class)
                .satisfies(e -> {
                    AttendanceConflictException c = (AttendanceConflictException) e;
                    assertThat(c.code()).isEqualTo("ESTADO_INVALIDO");
                    assertThat(c.currentState()).isEqualTo(AttendanceState.TRABAJANDO);
                });
        assertThat(eventCount(employee)).isEqualTo(1L);
    }

    @Test
    @DisplayName("ATT-06 · la misma clave con la misma carga devuelve el evento original")
    void idempotenciaMismaCarga() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        UUID key = UUID.randomUUID();
        PunchRequest request = req(employee, CENTER, PunchAction.ENTRADA, key);

        PunchResponse first = service.punch(TENANT, IDENTITY, null, request);
        PunchResponse replay = service.punch(TENANT, IDENTITY, null, request);

        assertThat(replay.eventId()).isEqualTo(first.eventId());
        assertThat(replay.state()).isEqualTo(first.state());
        assertThat(replay.occurredAt()).isEqualTo(first.occurredAt());
        assertThat(eventCount(employee)).isEqualTo(1L);   // el doble clic no duplica
    }

    @Test
    @DisplayName("ATT-07 · la misma clave con carga distinta da 409")
    void idempotenciaCargaDistinta() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        UUID key = UUID.randomUUID();
        service.punch(TENANT, IDENTITY, null, req(employee, CENTER, PunchAction.ENTRADA, key));

        assertThatThrownBy(() -> service.punch(TENANT, IDENTITY, null,
                req(employee, CENTER, PunchAction.INICIO_PAUSA, key)))
                .isInstanceOf(AttendanceConflictException.class)
                .hasFieldOrPropertyWithValue("code", "IDEMPOTENCIA_DISTINTA");
        assertThat(eventCount(employee)).isEqualTo(1L);
    }

    @Test
    @DisplayName("ATT-08 · salida sin entrada da conflicto, no un evento inventado")
    void salidaSinEntrada() throws SQLException {
        UUID employee = newEmployee(CENTER, true);

        assertThatThrownBy(() -> punch(employee, CENTER, PunchAction.SALIDA))
                .isInstanceOf(AttendanceConflictException.class)
                .hasFieldOrPropertyWithValue("code", "ESTADO_INVALIDO");
        assertThat(eventCount(employee)).isZero();
    }

    @Test
    @DisplayName("ATT-05 · dos claves simultaneas: solo una transicion se confirma")
    void dosClavesSimultaneas() throws Exception {
        UUID employee = newEmployee(CENTER, true);
        Callable<Object> task = () -> {
            try {
                return service.punch(TENANT, IDENTITY, null,
                        req(employee, CENTER, PunchAction.ENTRADA, UUID.randomUUID()));
            } catch (RuntimeException e) {
                return e;
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Object>> results = pool.invokeAll(List.of(task, task));
            long ok = results.stream().filter(f -> get(f) instanceof PunchResponse).count();
            long conflicts = results.stream()
                    .filter(f -> get(f) instanceof AttendanceConflictException).count();

            assertThat(ok).isEqualTo(1L);
            assertThat(conflicts).isEqualTo(1L);
            assertThat(eventCount(employee)).isEqualTo(1L);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("ATT-14 · con jornada abierta no se ficha en otro centro")
    void cambioDeCentroConJornadaAbierta() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        addCenterAssignment(employee, OTHER_CENTER);
        punch(employee, CENTER, PunchAction.ENTRADA);

        assertThatThrownBy(() -> punch(employee, OTHER_CENTER, PunchAction.ENTRADA))
                .isInstanceOf(AttendanceConflictException.class);
        assertThatThrownBy(() -> punch(employee, OTHER_CENTER, PunchAction.INICIO_PAUSA))
                .isInstanceOf(AttendanceConflictException.class)
                .hasFieldOrPropertyWithValue("code", "CENTRO_DISTINTO");

        // Cerrando la sesion si puede abrir otra en el nuevo centro.
        punch(employee, CENTER, PunchAction.SALIDA);
        assertThat(punch(employee, OTHER_CENTER, PunchAction.ENTRADA).state())
                .isEqualTo(AttendanceState.TRABAJANDO);
    }

    @Test
    @DisplayName("KIO-02 · no se ficha en un centro al que el empleado no esta adscrito")
    void centroNoPermitido() throws SQLException {
        UUID employee = newEmployee(CENTER, true);

        assertThatThrownBy(() -> punch(employee, OTHER_CENTER, PunchAction.ENTRADA))
                .isInstanceOf(PunchRejectedException.class)
                .hasFieldOrPropertyWithValue("code", "CENTRO_NO_PERMITIDO");
        assertThat(eventCount(employee)).isZero();
    }

    @Test
    @DisplayName("EMP-02 · un empleado sin periodo de empleo vigente no ficha")
    void empleoNoVigente() throws SQLException {
        UUID employee = newEmployee(CENTER, false);

        assertThatThrownBy(() -> punch(employee, CENTER, PunchAction.ENTRADA))
                .isInstanceOf(PunchRejectedException.class)
                .hasFieldOrPropertyWithValue("code", "EMPLEO_NO_VIGENTE");
    }

    @Test
    @DisplayName("TEN-01 · un empleado de otra empresa no es visible ni fichable")
    void empleadoDeOtroTenant() throws SQLException {
        UUID employee = newEmployee(CENTER, true);
        UUID otroTenant = UUID.randomUUID();

        assertThatThrownBy(() -> service.punch(otroTenant, IDENTITY, null,
                req(employee, CENTER, PunchAction.ENTRADA, UUID.randomUUID())))
                .isInstanceOf(PunchRejectedException.class)
                .hasFieldOrPropertyWithValue("code", "NO_ENCONTRADO");
    }

    // ------------------------------------------------------------ utilidades

    private static Object get(Future<Object> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void setTenant(Connection c, UUID tenantId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select set_config('app.current_tenant', ?, true)")) {
            ps.setString(1, tenantId.toString());
            ps.execute();
        }
    }

    private static void insertCenter(Connection c, UUID id, String code) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into center (tenant_id, id, code, name) values (?,?,?,?)")) {
            ps.setObject(1, TENANT);
            ps.setObject(2, id);
            ps.setString(3, code);
            ps.setString(4, "Centro " + code);
            ps.executeUpdate();
        }
    }

    private void addCenterAssignment(UUID employeeId, UUID centerId) throws SQLException {
        try (Connection c = LocalDatabase.asOwner()) {
            setTenant(c, TENANT);
            try (PreparedStatement ps = c.prepareStatement(
                    "insert into center_assignment (tenant_id, id, employee_id, center_id,"
                            + " from_date) values (?,?,?,?,?)")) {
                ps.setObject(1, TENANT);
                ps.setObject(2, UUID.randomUUID());
                ps.setObject(3, employeeId);
                ps.setObject(4, centerId);
                ps.setObject(5, HIRED);
                ps.executeUpdate();
            }
            c.commit();
        }
    }

    private long eventCount(UUID employeeId) throws SQLException {
        return scalarLong("select count(*) from punch_event where employee_id = ?", employeeId);
    }

    private long outboxCount(UUID eventId) throws SQLException {
        return scalarLong("select count(*) from outbox where dedup_key = ?", eventId.toString());
    }

    private long auditCount(UUID eventId) throws SQLException {
        return scalarLong("select count(*) from audit_event where resource_id = ?",
                eventId.toString());
    }

    private List<String> actions(UUID employeeId) throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT);
            try (PreparedStatement ps = c.prepareStatement(
                    "select action from punch_event where employee_id = ? order by sequence_no")) {
                ps.setObject(1, employeeId);
                try (ResultSet rs = ps.executeQuery()) {
                    List<String> found = new java.util.ArrayList<>();
                    while (rs.next()) {
                        found.add(rs.getString(1));
                    }
                    return found;
                }
            }
        }
    }

    private long scalarLong(String sql, Object parameter) throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT);
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setObject(1, parameter);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getLong(1) : -1L;
                }
            }
        }
    }
}
