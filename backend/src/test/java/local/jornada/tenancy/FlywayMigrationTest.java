package local.jornada.tenancy;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica que las migraciones se aplican desde cero con Flyway, que es el
 * camino real de dev/demo/produccion, no solo con psql.
 *
 * <p>Opera EXCLUSIVAMENTE sobre la base jornada_demo y aborta si la URL apunta
 * a otra: recrear el esquema es destructivo.
 */
@EnabledIf("local.jornada.tenancy.FlywayMigrationTest#demoDatabaseAvailable")
class FlywayMigrationTest {

    private static final String URL = url();

    private static String url() {
        String fromEnv = System.getenv("JORNADA_DEMO_DB_URL");
        return fromEnv == null || fromEnv.isBlank()
                ? "jdbc:postgresql://127.0.0.1:5432/jornada_demo"
                : fromEnv;
    }

    static boolean demoDatabaseAvailable() {
        if (!URL.endsWith("/jornada_demo")) {
            return false;   // guarda por nombre: nunca otra base
        }
        try (Connection c = owner()) {
            return c.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    private static Connection owner() throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", "jornada_owner");
        props.setProperty("password", LocalDatabase.ownerPassword());
        return DriverManager.getConnection(URL, props);
    }

    @Test
    @DisplayName("§2 · Flyway aplica las migraciones desde cero y deja el esquema protegido")
    void migraDesdeCero() throws SQLException {
        try (Connection c = owner(); Statement s = c.createStatement()) {
            s.execute("drop schema if exists public cascade");
            s.execute("drop schema if exists app cascade");
            s.execute("create schema public authorization jornada_owner");
            s.execute("revoke create on schema public from public");
        }

        MigrateResult result = Flyway.configure()
                .dataSource(URL, "jornada_owner", LocalDatabase.ownerPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();

        // Se compara contra los ficheros reales: añadir una migracion no deja
        // la prueba desactualizada en silencio.
        long esperadas;
        try (var files = java.nio.file.Files.list(
                java.nio.file.Path.of("src/main/resources/db/migration"))) {
            esperadas = files.filter(f -> f.getFileName().toString().endsWith(".sql")).count();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("no se pudo listar las migraciones", e);
        }
        assertThat(esperadas).isGreaterThanOrEqualTo(7);
        assertThat(result.success).isTrue();
        assertThat(result.migrationsExecuted).isEqualTo((int) esperadas);
        assertThat(result.targetSchemaVersion).isEqualTo(String.valueOf(esperadas));

        try (Connection c = owner(); Statement s = c.createStatement()) {
            // Toda tabla con tenant_id queda con RLS, FORCE y politica.
            try (ResultSet rs = s.executeQuery("""
                    select count(*) from pg_class c
                      join pg_namespace n on n.oid = c.relnamespace
                      join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id'
                     where n.nspname = 'public' and c.relkind = 'r'
                       and (not c.relrowsecurity or not c.relforcerowsecurity
                            or not exists (select 1 from pg_policy p where p.polrelid = c.oid))
                    """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isZero();
            }
            // El evento original queda append-only para el rol de aplicacion.
            try (ResultSet rs = s.executeQuery("""
                    select string_agg(privilege_type, ',' order by privilege_type)
                      from information_schema.table_privileges
                     where grantee = 'jornada_app' and table_name = 'punch_event'
                    """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("INSERT,SELECT");
            }
        }
    }
}
