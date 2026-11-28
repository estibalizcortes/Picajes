package local.jornada.tenancy;

import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Unidad de trabajo ligada a UN tenant. Fija {@code app.current_tenant} como
 * primera sentencia DENTRO de la transaccion y con alcance local a ella, para
 * que el pool no arrastre el valor a la siguiente peticion (D-004, TEN-04).
 *
 * <p>Sin este valor las politicas RLS no devuelven ni aceptan filas: el
 * aislamiento no depende de que el codigo recuerde filtrar por tenant_id.
 */
@ApplicationScoped
public class TenantTx {

    private static final String SET_TENANT = "select set_config('app.current_tenant', ?, true)";

    @Inject
    AgroalDataSource dataSource;

    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    @Transactional
    public <T> T inTenant(UUID tenantId, Work<T> work) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant activo obligatorio");
        }
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(SET_TENANT)) {
                ps.setString(1, tenantId.toString());
                ps.execute();
            }
            return work.run(connection);
        } catch (SQLException e) {
            throw new TenantAccessException("fallo de acceso en el tenant activo", e);
        }
    }

    /**
     * Transaccion sin tenant fijado: solo para tablas globales de plataforma,
     * que estan en repositorios separados de los datos laborales (spec §3).
     */
    @Transactional
    public <T> T platform(Work<T> work) {
        try (Connection connection = dataSource.getConnection()) {
            return work.run(connection);
        } catch (SQLException e) {
            throw new TenantAccessException("fallo de acceso global de plataforma", e);
        }
    }
}
