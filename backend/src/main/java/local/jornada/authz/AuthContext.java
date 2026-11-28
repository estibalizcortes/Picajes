package local.jornada.authz;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Contexto de autorizacion resuelto EN SERVIDOR desde la base de datos de
 * aplicacion. Nunca se aceptan roles ni tenant enviados por el navegador (§2).
 *
 * @param tenantId        tenant activo validado
 * @param identityId      identidad autenticada
 * @param employeeId      empleado vinculado a la membresia, o null
 * @param employeeActive  el empleado tiene periodo de empleo vigente
 * @param roles           asignaciones de rol vigentes y no revocadas
 * @param delegations     delegaciones explicitas vigentes (asterisco de la matriz)
 * @param customPermissions permisos de roles personalizados (plan Empresa)
 * @param authorizedCenters centros cubiertos por autorizacion documentada (ambito A)
 * @param authorizationFrom inicio del periodo autorizado (ambito A), inclusivo
 * @param authorizationToExcl fin del periodo autorizado (ambito A), exclusivo
 * @param stepUpAuthenticated se ha hecho reautenticacion reforzada en esta sesion
 */
public record AuthContext(UUID tenantId,
                          UUID identityId,
                          UUID employeeId,
                          boolean employeeActive,
                          Set<RoleAssignment> roles,
                          Set<Delegation> delegations,
                          Set<Permission> customPermissions,
                          Set<UUID> authorizedCenters,
                          LocalDate authorizationFrom,
                          LocalDate authorizationToExcl,
                          boolean stepUpAuthenticated) {

    /** Delegacion explicita de un permiso sensible en un ambito concreto. */
    public record Delegation(Permission permission, ScopeType scopeType, UUID scopeId) {
    }

    public boolean hasDelegation(Permission permission, ScopeType scopeType, UUID scopeId) {
        return delegations.stream().anyMatch(d -> d.permission() == permission
                && d.scopeType() == scopeType
                && (d.scopeId() == null || d.scopeId().equals(scopeId)));
    }
}
