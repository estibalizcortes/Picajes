package local.jornada.tenancy;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Aislamiento entre empresas comprobado contra PostgreSQL real.
 * Cubre TEN-04, TEN-05, TEN-07 y ATT-13 de la tabla de aceptacion.
 */
@EnabledIf("local.jornada.tenancy.RowLevelSecurityTest#databaseAvailable")
class RowLevelSecurityTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    private static final UUID TENANT_A = UUID.randomUUID();
    private static final UUID TENANT_B = UUID.randomUUID();
    private static final UUID CENTER_A = UUID.randomUUID();
    private static final UUID CENTER_B = UUID.randomUUID();
    private static final UUID EMPLOYEE_A = UUID.randomUUID();
    private static final UUID EVENT_A = UUID.randomUUID();

    @BeforeAll
    static void seed() throws SQLException {
        try (Connection c = LocalDatabase.asOwner()) {
            insertTenant(c, TENANT_A, "Empresa A");
            insertTenant(c, TENANT_B, "Empresa B");
            // El propietario tampoco escapa a FORCE ROW LEVEL SECURITY: tiene que
            // declarar en que tenant trabaja, igual que la aplicacion.
            setTenant(c, TENANT_A);
            insertCenter(c, TENANT_A, CENTER_A, "A1");
            insertEmployee(c, TENANT_A, EMPLOYEE_A, "E-A1");
            insertEvent(c, TENANT_A, EVENT_A, EMPLOYEE_A, CENTER_A);
            setTenant(c, TENANT_B);
            insertCenter(c, TENANT_B, CENTER_B, "B1");
            c.commit();
        }
    }

    @Test
    @DisplayName("TEN-01/TEN-02 · con el tenant A fijado solo se ven filas de A")
    void soloFilasDelTenantActivo() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT_A);
            assertThat(count(c, "select count(*) from center")).isEqualTo(1L);
            assertThat(scalar(c, "select code from center")).isEqualTo("A1");

            setTenant(c, TENANT_B);
            assertThat(scalar(c, "select code from center")).isEqualTo("B1");
            c.rollback();
        }
    }

    @Test
    @DisplayName("TEN-07 · sin app.current_tenant no se devuelve ninguna fila")
    void sinTenantCeroFilas() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            assertThat(count(c, "select count(*) from center")).isZero();
            assertThat(count(c, "select count(*) from employee")).isZero();
            assertThat(count(c, "select count(*) from punch_event")).isZero();
            c.rollback();
        }
    }

    @Test
    @DisplayName("TEN-07 · un tenant con formato invalido produce error controlado, no acceso")
    void tenantInvalidoNoDaAcceso() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            try (Statement s = c.createStatement()) {
                s.execute("select set_config('app.current_tenant', 'no-es-un-uuid', true)");
            }
            assertThatThrownBy(() -> count(c, "select count(*) from center"))
                    .isInstanceOf(SQLException.class);
            c.rollback();
        }
    }

    @Test
    @DisplayName("TEN-02 · escribir en otro tenant se rechaza por WITH CHECK")
    void noSePuedeEscribirEnOtroTenant() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT_A);
            assertThatThrownBy(() -> insertCenter(c, TENANT_B, UUID.randomUUID(), "INTRUSO"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("row-level security");
            c.rollback();
        }
    }

    @Test
    @DisplayName("TEN-05 · una FK a un centro de otra empresa se rechaza en la base de datos")
    void fkCruzadaRechazada() throws SQLException {
        try (Connection c = LocalDatabase.asOwner()) {
            setTenant(c, TENANT_A);
            assertThatThrownBy(() -> {
                try (PreparedStatement ps = c.prepareStatement(
                        "insert into team (tenant_id, id, center_id, name) values (?,?,?,?)")) {
                    ps.setObject(1, TENANT_A);
                    ps.setObject(2, UUID.randomUUID());
                    ps.setObject(3, CENTER_B);         // centro de la empresa B
                    ps.setString(4, "equipo cruzado");
                    ps.executeUpdate();
                }
            }).isInstanceOf(SQLException.class);
            c.rollback();
        }
    }

    @Test
    @DisplayName("TEN-04 · la conexion reutilizada tras un error no conserva el tenant anterior")
    void poolNoArrastraTenant() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT_A);
            assertThat(count(c, "select count(*) from center")).isEqualTo(1L);

            // Error dentro de la transaccion y rollback: simula el reciclado real.
            assertThatThrownBy(() -> count(c, "select 1 from tabla_que_no_existe"))
                    .isInstanceOf(SQLException.class);
            c.rollback();

            // Nueva transaccion sobre la MISMA conexion fisica, sin fijar tenant.
            assertThat(count(c, "select count(*) from center")).isZero();
            c.rollback();
        }
    }

    @Test
    @DisplayName("TEN-04 · el commit tampoco deja el tenant fijado para la siguiente transaccion")
    void tenantEsLocalALaTransaccion() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT_A);
            assertThat(count(c, "select count(*) from center")).isEqualTo(1L);
            c.commit();
            assertThat(count(c, "select count(*) from center")).isZero();
            c.rollback();
        }
    }

    @Test
    @DisplayName("ATT-13 · el rol de aplicacion no puede modificar ni borrar un evento original")
    void eventoOriginalEsAppendOnly() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            setTenant(c, TENANT_A);
            assertThat(count(c, "select count(*) from punch_event")).isEqualTo(1L);

            assertThatThrownBy(() -> {
                try (Statement s = c.createStatement()) {
                    s.executeUpdate("update punch_event set action = 'SALIDA'");
                }
            }).isInstanceOf(SQLException.class)
              .hasMessageContaining("permission denied");
            c.rollback();

            setTenant(c, TENANT_A);
            assertThatThrownBy(() -> {
                try (Statement s = c.createStatement()) {
                    s.executeUpdate("delete from punch_event");
                }
            }).isInstanceOf(SQLException.class)
              .hasMessageContaining("permission denied");
            c.rollback();
        }
    }

    @Test
    @DisplayName("§3 · el rol de aplicacion no tiene DDL ni puede desactivar RLS")
    void appNoTieneDdl() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            assertThatThrownBy(() -> {
                try (Statement s = c.createStatement()) {
                    s.execute("alter table center disable row level security");
                }
            }).isInstanceOf(SQLException.class);
            c.rollback();

            assertThatThrownBy(() -> {
                try (Statement s = c.createStatement()) {
                    s.execute("create table intruso (id int)");
                }
            }).isInstanceOf(SQLException.class);
            c.rollback();
        }
    }

    @Test
    @DisplayName("§3 · el rol de aplicacion no es superusuario ni tiene BYPASSRLS")
    void appSinPrivilegiosDeEscape() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "select rolsuper, rolbypassrls, rolcreatedb, rolcreaterole"
                            + " from pg_roles where rolname = 'jornada_app'");
                 ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBoolean("rolsuper")).isFalse();
                assertThat(rs.getBoolean("rolbypassrls")).isFalse();
                assertThat(rs.getBoolean("rolcreatedb")).isFalse();
                assertThat(rs.getBoolean("rolcreaterole")).isFalse();
            }
            c.rollback();
        }
    }

    @Test
    @DisplayName("§3 · toda tabla con tenant_id tiene RLS, FORCE y politica")
    void todasLasTablasProtegidas() throws SQLException {
        try (Connection c = LocalDatabase.asApp()) {
            String sql = """
                    select count(*) from pg_class c
                      join pg_namespace n on n.oid = c.relnamespace
                      join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id'
                     where n.nspname = 'public' and c.relkind = 'r'
                       and (not c.relrowsecurity or not c.relforcerowsecurity
                            or not exists (select 1 from pg_policy p where p.polrelid = c.oid))
                    """;
            assertThat(count(c, sql)).isZero();
            assertThat(count(c, """
                    select count(*) from pg_class c
                      join pg_namespace n on n.oid = c.relnamespace
                      join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id'
                     where n.nspname = 'public' and c.relkind = 'r'
                    """)).isGreaterThanOrEqualTo(40L);
            c.rollback();
        }
    }

    // ------------------------------------------------------------- utilidades

    private static void setTenant(Connection c, UUID tenantId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select set_config('app.current_tenant', ?, true)")) {
            ps.setString(1, tenantId.toString());
            ps.execute();
        }
    }

    private static void insertTenant(Connection c, UUID id, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into tenant (id, legal_name, commercial_name) values (?,?,?)")) {
            ps.setObject(1, id);
            ps.setString(2, name + " SL");
            ps.setString(3, name);
            ps.executeUpdate();
        }
    }

    private static void insertCenter(Connection c, UUID tenantId, UUID id, String code)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into center (tenant_id, id, code, name) values (?,?,?,?)")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, id);
            ps.setString(3, code);
            ps.setString(4, "Centro " + code);
            ps.executeUpdate();
        }
    }

    private static void insertEmployee(Connection c, UUID tenantId, UUID id, String code)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into employee (tenant_id, id, employee_code, display_name) values (?,?,?,?)")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, id);
            ps.setString(3, code);
            ps.setString(4, "Empleado " + code);
            ps.executeUpdate();
        }
    }

    private static void insertEvent(Connection c, UUID tenantId, UUID id, UUID employeeId,
                                    UUID centerId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                insert into punch_event (tenant_id, id, employee_id, center_id, action,
                                         occurred_at, center_tz, source)
                values (?,?,?,?, 'ENTRADA', now(), 'Europe/Madrid', 'WEB')
                """)) {
            ps.setObject(1, tenantId);
            ps.setObject(2, id);
            ps.setObject(3, employeeId);
            ps.setObject(4, centerId);
            ps.executeUpdate();
        }
    }

    private static long count(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : -1L;
        }
    }

    private static String scalar(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @SuppressWarnings("unused")
    private static LocalDate unused() {
        return LocalDate.now();
    }
}
