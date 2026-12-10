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
 * Unidad de trabajo ligada a UN tenant. Fija {@code app.current_tenant} (y, si
 * se conoce, {@code app.current_identity}) como primeras sentencias DENTRO de la
 * transaccion y con alcance local a ella, para que el pool no arrastre los
 * valores a la siguiente peticion (D-004, TEN-04).
 *
 * <p>Sin esos valores las politicas RLS no devuelven ni aceptan filas: el
 * aislamiento no depende de que el codigo recuerde filtrar por tenant_id.
 */
@ApplicationScoped
public class TenantTx {

    private static final String SET_TENANT = "select set_config('app.current_tenant', ?, true)";
    private static final String SET_IDENTITY = "select set_config('app.current_identity', ?, true)";
    private static final String SET_PLATFORM = "select set_config('app.platform', 'on', true)";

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
        return run("fallo de acceso en el tenant activo", connection -> {
            setLocal(connection, SET_TENANT, tenantId);
            return work.run(connection);
        });
    }

    /** Igual que {@link #inTenant}, añadiendo la identidad autenticada. */
    @Transactional
    public <T> T inTenantAs(UUID tenantId, UUID identityId, Work<T> work) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant activo obligatorio");
        }
        return run("fallo de acceso en el tenant activo", connection -> {
            setLocal(connection, SET_TENANT, tenantId);
            setLocal(connection, SET_IDENTITY, identityId);
            return work.run(connection);
        });
    }

    /**
     * Transaccion con identidad pero sin tenant: unicamente para que una persona
     * lea sus propias membresias (politica {@code membership_self}) y para las
     * tablas globales de plataforma. No da acceso a ningun dato laboral.
     */
    @Transactional
    public <T> T forIdentity(UUID identityId, Work<T> work) {
        if (identityId == null) {
            throw new IllegalArgumentException("identidad obligatoria");
        }
        return run("fallo de acceso de la identidad", connection -> {
            setLocal(connection, SET_IDENTITY, identityId);
            return work.run(connection);
        });
    }

    /**
     * Contexto de PLATAFORMA: ve y gestiona licencias y facturacion de todas las
     * empresas. Solo se invoca desde servicios de plataforma, tras comprobar un rol
     * de plataforma. No da acceso a datos laborales: sus tablas siguen con RLS por tenant.
     */
    @Transactional
    public <T> T asPlatform(UUID identityId, Work<T> work) {
        return run("fallo de acceso de plataforma", connection -> {
            try (PreparedStatement ps = connection.prepareStatement(SET_PLATFORM)) {
                ps.execute();
            }
            if (identityId != null) {
                setLocal(connection, SET_IDENTITY, identityId);
            }
            return work.run(connection);
        });
    }

    /** Transaccion sin tenant ni identidad: solo tablas globales de plataforma. */
    @Transactional
    public <T> T platform(Work<T> work) {
        return run("fallo de acceso global de plataforma", work);
    }

    private <T> T run(String errorMessage, Work<T> work) {
        try (Connection connection = dataSource.getConnection()) {
            return work.run(connection);
        } catch (SQLException e) {
            throw new TenantAccessException(errorMessage, e);
        }
    }

    private void setLocal(Connection connection, String sql, UUID value) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, value == null ? "" : value.toString());
            ps.execute();
        }
    }
}
