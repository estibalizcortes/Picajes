package local.jornada.authz;

import java.util.UUID;

/** Asignacion efectiva de un rol con su ambito concreto. */
public record RoleAssignment(RoleCode role, ScopeType scopeType, UUID scopeId) {

    public RoleAssignment {
        if (scopeType == ScopeType.ASSIGNED) {
            throw new IllegalArgumentException("ASSIGNED es un marcador de la matriz, no un ambito real");
        }
    }
}
