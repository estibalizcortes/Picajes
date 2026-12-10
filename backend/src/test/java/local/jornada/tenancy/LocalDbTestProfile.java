package local.jornada.tenancy;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/**
 * Perfil de prueba: apunta a la base local jornada_test con el rol de
 * aplicacion. Las credenciales se leen del fichero local generado por
 * scripts/db-local.sh, nunca de constantes en el codigo.
 */
public class LocalDbTestProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                "quarkus.datasource.jdbc.url", LocalDatabase.URL,
                "quarkus.datasource.username", "jornada_app",
                "quarkus.datasource.password", LocalDatabase.appPassword(),
                // Flyway usa el rol propietario; en test el esquema ya lo aplica
                // scripts/db-local.sh, asi que aqui no migra al arrancar.
                "quarkus.flyway.jdbc-url", LocalDatabase.URL,
                "quarkus.flyway.username", "jornada_owner",
                "quarkus.flyway.password", LocalDatabase.ownerPassword(),
                "quarkus.flyway.migrate-at-start", "false",
                "quarkus.oidc.tenant-enabled", "false",
                "jornada.session.key", java.util.Base64.getEncoder().encodeToString(new byte[32]));
    }
}
