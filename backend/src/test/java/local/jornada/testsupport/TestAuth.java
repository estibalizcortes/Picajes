package local.jornada.testsupport;

import local.jornada.authz.AuthContext;
import local.jornada.authz.RoleAssignment;
import local.jornada.authz.RoleCode;
import local.jornada.authz.ScopeType;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/** Contextos de autorizacion para pruebas de servicio, sin pasar por HTTP ni OIDC. */
public final class TestAuth {

    private TestAuth() {
    }

    public static AuthContext admin(UUID tenant) {
        return new AuthContext(tenant, TestData.identity("ctx"), null, false,
                Set.of(new RoleAssignment(RoleCode.EMPRESA_ADMIN, ScopeType.T, null)),
                Set.of(), Set.of(), Set.of(), null, null, true);
    }

    /** RRHH limitado a un centro (ambito asignado). */
    public static AuthContext hrOfCenter(UUID tenant, UUID center) {
        return new AuthContext(tenant, TestData.identity("ctx"), null, false,
                Set.of(new RoleAssignment(RoleCode.RRHH, ScopeType.C, center)),
                Set.of(), Set.of(), Set.of(), null, null, true);
    }

    public static AuthContext worker(UUID tenant, UUID employee) {
        return new AuthContext(tenant, TestData.identity("ctx"), employee, true,
                Set.of(new RoleAssignment(RoleCode.TRABAJADOR, ScopeType.P, null)),
                Set.of(), Set.of(), Set.of(), null, null, false);
    }

    public static AuthContext with(UUID tenant, UUID employee, RoleCode role, ScopeType scope, UUID scopeId) {
        return new AuthContext(tenant, TestData.identity("ctx"), employee, employee != null,
                Set.of(new RoleAssignment(role, scope, scopeId)),
                Set.of(), Set.of(), scope == ScopeType.A ? Set.of(scopeId) : Set.of(),
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), false);
    }
}
