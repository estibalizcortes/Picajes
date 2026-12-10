package local.jornada.authz;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.tenancy.TenantTx;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Construye el {@link AuthContext} leyendo la base de datos de aplicacion.
 *
 * <p>El proveedor OIDC solo responde "quien eres". Los roles, el ambito y el
 * tenant salen de aqui, dentro de la transaccion del tenant reclamado: si la
 * identidad no tiene membresia activa en ese tenant, RLS no devuelve nada y la
 * peticion se deniega sin confirmar si el tenant existe (spec §2 y §5).
 */
@ApplicationScoped
public class AuthContextResolver {

    @Inject
    TenantTx tx;

    @Inject
    Clock clock;

    @Inject
    ObjectMapper json;

    /** Vacio si la identidad no tiene membresia activa en ese tenant. */
    public Optional<AuthContext> resolve(UUID tenantId, UUID identityId, boolean stepUp) {
        return tx.inTenant(tenantId, connection -> {
            Membership membership = loadMembership(connection, identityId);
            if (membership == null) {
                return Optional.empty();
            }
            LocalDate today = LocalDate.now(clock);
            boolean employeeActive = membership.employeeId() != null
                    && hasActiveEmployment(connection, membership.employeeId(), today);

            List<RoleRow> roleRows = loadRoles(connection, membership.id(), today);
            Set<RoleAssignment> roles = new HashSet<>();
            Set<UUID> authorizedCenters = new HashSet<>();
            LocalDate authFrom = null;
            LocalDate authTo = null;
            Set<UUID> customRoleIds = new HashSet<>();

            for (RoleRow row : roleRows) {
                ScopeType scope = ScopeType.valueOf(row.scopeType());
                roles.add(new RoleAssignment(RoleCode.valueOf(row.roleCode()), scope, row.scopeId()));
                if (scope == ScopeType.A) {
                    if (row.scopeId() != null) {
                        authorizedCenters.add(row.scopeId());
                    }
                    authFrom = authFrom == null || row.validFrom().isBefore(authFrom)
                            ? row.validFrom() : authFrom;
                    LocalDate to = row.validToExcl() != null ? row.validToExcl() : LocalDate.MAX;
                    authTo = authTo == null || to.isAfter(authTo) ? to : authTo;
                }
                if (row.customRoleId() != null) {
                    customRoleIds.add(row.customRoleId());
                }
            }

            return Optional.of(new AuthContext(tenantId, identityId, membership.employeeId(),
                    employeeActive, Set.copyOf(roles),
                    loadDelegations(connection, membership.id()),
                    loadCustomPermissions(connection, customRoleIds),
                    Set.copyOf(authorizedCenters), authFrom, authTo, stepUp));
        });
    }

    // --------------------------------------------------------------- consultas

    private record Membership(UUID id, UUID employeeId) {
    }

    private record RoleRow(String roleCode, String scopeType, UUID scopeId, UUID customRoleId,
                           LocalDate validFrom, LocalDate validToExcl) {
    }

    private Membership loadMembership(Connection c, UUID identityId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select id, employee_id from membership"
                        + " where identity_id = ? and status = 'ACTIVA'")) {
            ps.setObject(1, identityId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? new Membership(rs.getObject("id", UUID.class),
                                         rs.getObject("employee_id", UUID.class))
                        : null;
            }
        }
    }

    private boolean hasActiveEmployment(Connection c, UUID employeeId, LocalDate day)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select 1 from employment_period p"
                        + " join employee e on e.tenant_id = p.tenant_id and e.id = p.employee_id"
                        + " where p.employee_id = ? and e.status = 'ACTIVO' and p.start_date <= ?"
                        + " and (p.end_date_excl is null or p.end_date_excl > ?)")) {
            ps.setObject(1, employeeId);
            ps.setObject(2, day);
            ps.setObject(3, day);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private List<RoleRow> loadRoles(Connection c, UUID membershipId, LocalDate day)
            throws SQLException {
        List<RoleRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "select role_code, scope_type, scope_id, custom_role_id, valid_from, valid_to_excl"
                        + " from role_assignment where membership_id = ? and revoked_at is null"
                        + " and valid_from <= ?"
                        + " and (valid_to_excl is null or valid_to_excl > ?)")) {
            ps.setObject(1, membershipId);
            ps.setObject(2, day);
            ps.setObject(3, day);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDate to = rs.getObject("valid_to_excl", LocalDate.class);
                    rows.add(new RoleRow(rs.getString("role_code"), rs.getString("scope_type"),
                            rs.getObject("scope_id", UUID.class),
                            rs.getObject("custom_role_id", UUID.class),
                            rs.getObject("valid_from", LocalDate.class), to));
                }
            }
        }
        return rows;
    }

    private Set<AuthContext.Delegation> loadDelegations(Connection c, UUID membershipId)
            throws SQLException {
        Set<AuthContext.Delegation> result = new HashSet<>();
        try (PreparedStatement ps = c.prepareStatement(
                "select permission_code, scope_type, scope_id from approval_delegation"
                        + " where membership_id = ? and revoked_at is null")) {
            ps.setObject(1, membershipId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    permissionOf(rs.getString("permission_code")).ifPresent(p ->
                            result.add(new AuthContext.Delegation(p,
                                    ScopeType.valueOf(rsString(rs, "scope_type")),
                                    rsUuid(rs, "scope_id"))));
                }
            }
        }
        return result;
    }

    private Set<Permission> loadCustomPermissions(Connection c, Set<UUID> customRoleIds)
            throws SQLException {
        if (customRoleIds.isEmpty()) {
            return Set.of();
        }
        Set<Permission> result = new HashSet<>();
        try (PreparedStatement ps = c.prepareStatement(
                "select permissions from custom_role where id = any (?)")) {
            ps.setArray(1, c.createArrayOf("uuid", customRoleIds.toArray()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    for (String code : readCodes(rs.getString("permissions"))) {
                        // Un permiso reservado jamas entra, ni aunque este en la fila.
                        permissionOf(code).filter(p -> !p.reserved()).ifPresent(result::add);
                    }
                }
            }
        }
        return result;
    }

    private List<String> readCodes(String rawJson) throws SQLException {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            return json.readerForListOf(String.class).readValue(rawJson);
        } catch (Exception e) {
            throw new SQLException("permisos de rol personalizado ilegibles", e);
        }
    }

    private Optional<Permission> permissionOf(String code) {
        for (Permission p : Permission.values()) {
            if (p.code().equals(code)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();   // codigo desconocido: se ignora, no se concede nada
    }

    private static String rsString(ResultSet rs, String column) {
        try {
            return rs.getString(column);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static UUID rsUuid(ResultSet rs, String column) {
        try {
            return rs.getObject(column, UUID.class);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
