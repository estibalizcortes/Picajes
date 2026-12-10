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

    /** Fixtures de plataforma (licencias, facturacion): requieren el contexto de plataforma. */
    public static void asPlatform(Tx work) {
        try (Connection c = LocalDatabase.asOwner()) {
            exec(c, "select set_config('app.platform', 'on', true)");
            work.run(c);
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("fixture de plataforma fallido", e);
        }
    }

    public static final UUID PLAN_ESENCIAL = UUID.fromString("00000000-0000-4000-8000-0000000000b1");
    public static final UUID PLAN_PROFESIONAL = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
    public static final UUID PLAN_EMPRESA = UUID.fromString("00000000-0000-4000-8000-0000000000b3");

    public static void subscription(UUID tenant, UUID planVersion, String status, LocalDate trialEnd,
                                    LocalDate periodEnd, LocalDate graceEnd, LocalDate cancelledOn,
                                    boolean handover) {
        asPlatform(c -> exec(c,
                "insert into subscription (id, tenant_id, plan_version_id, status, trial_end_on,"
                        + " period_end_on, grace_end_on, cancelled_on, handover_confirmed)"
                        + " values (gen_random_uuid(), ?::uuid, ?::uuid, ?, ?::date, ?::date, ?::date, ?::date, ?::boolean)",
                tenant.toString(), planVersion.toString(), status,
                trialEnd == null ? null : trialEnd.toString(),
                periodEnd == null ? null : periodEnd.toString(),
                graceEnd == null ? null : graceEnd.toString(),
                cancelledOn == null ? null : cancelledOn.toString(),
                Boolean.toString(handover)));
    }

    /** Version de plan nueva (otro cupo y precio) del plan Esencial, para pruebas de cupos y precios. */
    public static UUID planVersion(int maxEmployees, int maxCenters, long priceCents) {
        UUID id = UUID.randomUUID();
        asPlatform(c -> exec(c,
                "insert into plan_version (id, plan_id, version_no, price_cents, max_active_employees,"
                        + " max_active_centers, max_terminals_per_center, modules, effective_from)"
                        + " values (?::uuid, '00000000-0000-4000-8000-0000000000a1', ?::int, ?::bigint, ?::int, ?::int, 1,"
                        + " '[\"FICHAJE\",\"HISTORIAL\",\"CORRECCIONES\",\"EXPORT_LEGAL\",\"QUIOSCO\"]'::jsonb,"
                        + " date '2026-01-01')",
                id.toString(), Integer.toString((int) (Math.abs(id.getMostSignificantBits()) % 1_000_000) + 100),
                Long.toString(priceCents), Integer.toString(maxEmployees), Integer.toString(maxCenters)));
        return id;
    }

    /** Suscripcion ACTIVA vigente hasta fin de 2099: para pruebas que no tratan de licencias. */
    public static void activeSubscription(UUID tenant, UUID planVersion) {
        subscription(tenant, planVersion, "ACTIVE", null, LocalDate.of(2099, 12, 31), null, null, false);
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

    /** Evento original con instante explicito (la aplicacion usa el reloj del servidor). */
    public static UUID punchEvent(UUID tenant, UUID employee, UUID center, String action, java.time.Instant at,
                                  String tz) {
        UUID id = UUID.randomUUID();
        inTenant(tenant, c -> exec(c,
                "insert into punch_event (tenant_id, id, employee_id, center_id, action, occurred_at, center_tz,"
                        + " source) values (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?::timestamptz, ?, 'WEB')",
                tenant.toString(), id.toString(), employee.toString(), center.toString(), action, at.toString(), tz));
        return id;
    }

    /** Traslada a un empleado: cierra su asignacion de centro abierta y abre otra a la fecha dada. */
    public static void transfer(UUID tenant, UUID employee, UUID newCenter, LocalDate date) {
        inTenant(tenant, c -> {
            exec(c, "update center_assignment set to_date_excl = ?::date where employee_id = ?::uuid"
                    + " and to_date_excl is null", date.toString(), employee.toString());
            exec(c, "insert into center_assignment (tenant_id, id, employee_id, center_id, from_date)"
                    + " values (?::uuid, gen_random_uuid(), ?::uuid, ?::uuid, ?::date)",
                    tenant.toString(), employee.toString(), newCenter.toString(), date.toString());
        });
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
