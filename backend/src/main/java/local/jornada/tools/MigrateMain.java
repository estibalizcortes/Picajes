package local.jornada.tools;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

/**
 * Aplica las migraciones con Flyway usando el rol PROPIETARIO. Es la unica via de
 * migracion: la usan scripts/db-local.sh, el contenedor de migracion de Docker y
 * las bases externas (Neon). El rol de aplicacion nunca ejecuta DDL.
 *
 * Variables: JORNADA_DB_URL, JORNADA_DB_OWNER_USER, JORNADA_DB_OWNER_PASSWORD.
 */
public final class MigrateMain {

    private MigrateMain() {
    }

    public static void main(String[] args) {
        String url = require("JORNADA_DB_URL");
        String user = require("JORNADA_DB_OWNER_USER");
        String password = require("JORNADA_DB_OWNER_PASSWORD");

        MigrateResult result = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        System.out.println("migraciones aplicadas: " + result.migrationsExecuted
                + " - version de esquema: " + result.targetSchemaVersion);
        if (!result.success) {
            System.exit(1);
        }
    }

    private static String require(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            System.err.println("falta la variable de entorno " + name);
            System.exit(2);
        }
        return value;
    }
}
