package local.jornada.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.Arc;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Auditoria append-only, separada de los logs tecnicos (spec §11). Se escribe en la
 * MISMA transaccion que el cambio: o se registran ambos o ninguno. Guarda antes y
 * despues minimizados; nunca PIN, tokens ni contrasenas.
 */
@ApplicationScoped
public class AuditService {

    @Inject
    ObjectMapper json;

    @Inject
    CorrelationIdFilter.Holder correlation;

    public void log(Connection c, AuthContext ctx, String action, String resourceType,
                    Object resourceId, Object before, Object after, String reason)
            throws SQLException {
        write(c, ctx.tenantId(), ctx.identityId(), action, resourceType, resourceId,
                before, after, reason, "OK");
    }

    /** Registra un intento denegado: tambien es evidencia (SUP-03). */
    public void denied(Connection c, UUID tenantId, UUID identityId, String action,
                       String resourceType, Object resourceId, String reason) throws SQLException {
        write(c, tenantId, identityId, action, resourceType, resourceId, null, null, reason, "DENEGADO");
    }

    private void write(Connection c, UUID tenantId, UUID identityId, String action,
                       String resourceType, Object resourceId, Object before, Object after,
                       String reason, String result) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into audit_event (tenant_id, actor_identity_id, action, resource_type,"
                        + " resource_id, before_state, after_state, reason, result, correlation_id)"
                        + " values (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, identityId);
            ps.setString(3, action);
            ps.setString(4, resourceType);
            ps.setString(5, resourceId == null ? null : resourceId.toString());
            ps.setString(6, toJson(before));
            ps.setString(7, toJson(after));
            ps.setString(8, reason);
            ps.setString(9, result);
            ps.setString(10, correlationId());
            ps.executeUpdate();
        }
    }

    /** Los jobs de fondo escriben auditoria sin peticion HTTP: sin contexto, sin correlacion. */
    private String correlationId() {
        return Arc.container().requestContext().isActive() ? correlation.value() : null;
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("no se pudo serializar la auditoria", e);
        }
    }
}
