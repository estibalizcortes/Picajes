package local.jornada.identity;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.tenancy.TenantTx;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * Busca la identidad de aplicacion que corresponde a un sujeto OIDC.
 *
 * <p>Enlace en el primer inicio de sesion: si el sujeto no esta registrado se
 * coteja el {@code preferred_username} del realm, que es unico por construccion,
 * y se guarda el sujeto. A partir de ahi solo vale la coincidencia exacta de
 * sujeto, asi que renombrar un usuario en el IdP no permite suplantar a nadie.
 */
@ApplicationScoped
public class IdentityDirectory {

    @Inject
    TenantTx tx;

    public Optional<IdentityRecord> findBySubject(String subject, String preferredUsername) {
        return tx.platform(connection -> {
            Optional<IdentityRecord> bySubject = selectBy(connection,
                    "select id, username, mfa_enrolled, status from identity where oidc_subject = ?",
                    subject);
            if (bySubject.isPresent()) {
                return bySubject;
            }
            if (preferredUsername == null || preferredUsername.isBlank()) {
                return Optional.empty();
            }
            Optional<IdentityRecord> byUsername = selectBy(connection,
                    "select id, username, mfa_enrolled, status from identity"
                            + " where username = ? and oidc_subject is null",
                    preferredUsername.toLowerCase());
            if (byUsername.isEmpty()) {
                return Optional.empty();
            }
            link(connection, byUsername.get().id(), subject);
            return byUsername;
        });
    }

    private Optional<IdentityRecord> selectBy(Connection c, String sql, String parameter)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, parameter);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(new IdentityRecord(rs.getObject("id", UUID.class),
                                rs.getString("username"), rs.getBoolean("mfa_enrolled"),
                                rs.getString("status")))
                        : Optional.empty();
            }
        }
    }

    private void link(Connection c, UUID identityId, String subject) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "update identity set oidc_subject = ?, updated_at = now()"
                        + " where id = ? and oidc_subject is null")) {
            ps.setString(1, subject);
            ps.setObject(2, identityId);
            ps.executeUpdate();
        }
    }

    /** Marca el enrolamiento de MFA observado en el IdP. */
    public void recordMfaEnrolled(UUID identityId, boolean enrolled) {
        tx.platform(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "update identity set mfa_enrolled = ?, updated_at = now()"
                            + " where id = ? and mfa_enrolled <> ?")) {
                ps.setBoolean(1, enrolled);
                ps.setObject(2, identityId);
                ps.setBoolean(3, enrolled);
                ps.executeUpdate();
            }
            return null;
        });
    }

    /**
     * Membresias activas de la identidad. Se apoya en la politica
     * {@code membership_self} (V8): la consulta solo ve las filas de esta
     * identidad, en cualquier empresa, y nada mas.
     */
    public java.util.List<Membership> membershipsOf(UUID identityId) {
        return tx.forIdentity(identityId, connection -> {
            java.util.List<Membership> result = new java.util.ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                    "select m.tenant_id, t.commercial_name from membership m"
                            + " join tenant t on t.id = m.tenant_id"
                            + " where m.identity_id = ? and m.status = 'ACTIVA'"
                            + " and t.status = 'ACTIVA'"
                            + " order by t.commercial_name")) {
                ps.setObject(1, identityId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        result.add(new Membership(rs.getObject(1, UUID.class), rs.getString(2)));
                    }
                }
            }
            return result;
        });
    }

    public record Membership(UUID tenantId, String commercialName) {
    }
}
