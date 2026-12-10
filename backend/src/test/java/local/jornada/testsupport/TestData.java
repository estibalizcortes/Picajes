package local.jornada.testsupport;

import local.jornada.tenancy.LocalDatabase;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Fixtures de BD para pruebas. Se escriben con el rol propietario, que tambien esta
 * sujeto a FORCE ROW LEVEL SECURITY, asi que cada insercion declara su tenant igual
 * que lo haria la aplicacion. Cada llamada crea datos nuevos con ids aleatorios para
 * que las pruebas no se contaminen entre si.
 */
public final class TestData {

    private TestData() {
    }

    public interface Tx {
        void run(Connection c) throws SQLException;
    }

    /** Ejecuta fixtures de un tenant en una transaccion con el tenant declarado. */
    public static void inTenant(UUID tenant, Tx work) {
        try (Connection c = LocalDatabase.asOwner()) {
            exec(c, "select set_config('app.current_tenant', ?, true)", tenant.toString());
            work.run(c);
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("fixture fallido", e);
        }
    }

    public static UUID tenant(String name) {
        UUID id = UUID.randomUUID();
        try (Connection c = LocalDatabase.asOwner()) {
            exec(c, "insert into tenant (id, legal_name, commercial_name) values (?::uuid, ?, ?)",
                    id.toString(), name + " SL", name);
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return id;
    }

    public static UUID identity(String usernamePrefix) {
        UUID id = UUID.randomUUID();
        try (Connection c = LocalDatabase.asOwner()) {
            exec(c, "insert into identity (id, username) values (?::uuid, ?)", id.toString(),
                    usernamePrefix + "-" + id.toString().substring(0, 8));
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return id;
    }

    public static UUID center(UUID tenant, String code) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> exec(c,
                "insert into center (tenant_id, id, code, name) values (?::uuid, ?::uuid, ?, ?)",
                tenant.toString(), id.toString(), code, "Centro " + code));
        return id;
    }

    /** Empleado activo con periodo vigente y adscrito al centro. */
    public static UUID employee(UUID tenant, UUID center, String code) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> {
            exec(c, "insert into employee (tenant_id, id, employee_code, display_name)"
                    + " values (?::uuid, ?::uuid, ?, ?)", tenant.toString(), id.toString(), code, "Emp " + code);
            exec(c, "insert into employment_period (tenant_id, id, employee_id, start_date)"
                    + " values (?::uuid, gen_random_uuid(), ?::uuid, ?::date)",
                    tenant.toString(), id.toString(), LocalDate.of(2026, 1, 1).toString());
            exec(c, "insert into center_assignment (tenant_id, id, employee_id, center_id, from_date)"
                    + " values (?::uuid, gen_random_uuid(), ?::uuid, ?::uuid, ?::date)",
                    tenant.toString(), id.toString(), center.toString(), LocalDate.of(2026, 1, 1).toString());
        });
        return id;
    }

    public static UUID membership(UUID tenant, UUID identity, UUID employeeOrNull) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> exec(c,
                "insert into membership (tenant_id, id, identity_id, employee_id)"
                        + " values (?::uuid, ?::uuid, ?::uuid, ?::uuid)",
                tenant.toString(), id.toString(), identity.toString(),
                employeeOrNull == null ? null : employeeOrNull.toString()));
        return id;
    }

    public static UUID role(UUID tenant, UUID membership, String roleCode, String scopeType, UUID scopeId) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> exec(c,
                "insert into role_assignment (tenant_id, id, membership_id, role_code, scope_type, scope_id,"
                        + " valid_from) values (?::uuid, ?::uuid, ?::uuid, ?, ?, ?::uuid, date '2026-01-01')",
                tenant.toString(), id.toString(), membership.toString(), roleCode, scopeType,
                scopeId == null ? null : scopeId.toString()));
        return id;
    }

    public static void revokeRole(UUID tenant, UUID roleAssignment) {
        inTenant(tenant, c -> exec(c,
                "update role_assignment set revoked_at = now() where id = ?::uuid", roleAssignment.toString()));
    }

    public static void delegation(UUID tenant, UUID membership, String permission, String scopeType,
                                  UUID scopeId, UUID grantedBy) {
        inTenant(tenant, c -> exec(c,
                "insert into approval_delegation (tenant_id, id, membership_id, permission_code,"
                        + " scope_type, scope_id, granted_by)"
                        + " values (?::uuid, gen_random_uuid(), ?::uuid, ?, ?, ?::uuid, ?::uuid)",
                tenant.toString(), membership.toString(), permission, scopeType,
                scopeId == null ? null : scopeId.toString(), grantedBy.toString()));
    }

    public static UUID customRole(UUID tenant, String name, String permissionsJson) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> exec(c,
                "insert into custom_role (tenant_id, id, name, permissions)"
                        + " values (?::uuid, ?::uuid, ?, ?::jsonb)",
                tenant.toString(), id.toString(), name, permissionsJson));
        return id;
    }

    public static UUID customRoleAssignment(UUID tenant, UUID membership, UUID customRole) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> exec(c,
                "insert into role_assignment (tenant_id, id, membership_id, role_code, custom_role_id,"
                        + " scope_type, valid_from) values (?::uuid, ?::uuid, ?::uuid, 'PERSONALIZADO', ?::uuid,"
                        + " 'T', date '2026-01-01')",
                tenant.toString(), id.toString(), membership.toString(), customRole.toString()));
        return id;
    }

    private static void exec(Connection c, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            ps.execute();
        }
    }
}
