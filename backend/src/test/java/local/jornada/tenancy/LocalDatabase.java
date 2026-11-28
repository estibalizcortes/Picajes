package local.jornada.tenancy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Acceso a la base de datos local de pruebas. PostgreSQL real, nunca H2: las
 * garantias que se prueban aqui (RLS, FORCE, privilegios de tabla, FK
 * compuestas) no existen en una base en memoria.
 *
 * <p>Las credenciales se leen del entorno y, si no estan, del fichero local
 * {@code infra/secrets/db.env} que genera scripts/db-local.sh y que Git ignora.
 */
public final class LocalDatabase {

    public static final String URL = env("JORNADA_TEST_DB_URL",
            "jdbc:postgresql://127.0.0.1:5432/jornada_test");

    private static final Map<String, String> SECRETS = loadSecrets();

    private LocalDatabase() {
    }

    public static String appPassword() {
        return secret("JORNADA_DB_APP_PASSWORD");
    }

    public static String ownerPassword() {
        return secret("JORNADA_DB_OWNER_PASSWORD");
    }

    public static Connection asOwner() throws SQLException {
        return connect("jornada_owner", secret("JORNADA_DB_OWNER_PASSWORD"));
    }

    public static Connection asApp() throws SQLException {
        return connect("jornada_app", secret("JORNADA_DB_APP_PASSWORD"));
    }

    public static boolean available() {
        try (Connection c = asApp()) {
            return c.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    private static Connection connect(String user, String password) throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", user);
        props.setProperty("password", password);
        Connection connection = DriverManager.getConnection(URL, props);
        connection.setAutoCommit(false);
        return connection;
    }

    private static String secret(String key) {
        String fromEnv = System.getenv(key);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }
        String value = SECRETS.get(key);
        if (value == null) {
            throw new IllegalStateException("Falta " + key
                    + ": ejecuta scripts/db-local.sh provision antes de las pruebas");
        }
        return value;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static Map<String, String> loadSecrets() {
        Map<String, String> values = new HashMap<>();
        Path file = Path.of(System.getProperty("user.dir")).resolve("../infra/secrets/db.env")
                .normalize();
        if (!Files.exists(file)) {
            return values;
        }
        try {
            for (String line : Files.readAllLines(file)) {
                if (line.startsWith("#") || !line.contains("=")) {
                    continue;
                }
                int eq = line.indexOf('=');
                values.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
        } catch (IOException e) {
            throw new IllegalStateException("no se pudo leer " + file, e);
        }
        return values;
    }
}
