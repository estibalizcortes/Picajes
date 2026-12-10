package local.jornada.authz;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Decision de autorizacion. Funcion pura sobre el contexto resuelto en servidor:
 * misma entrada, misma salida, y por eso comprobable celda a celda de la matriz.
 *
 * <p>Reglas transversales implementadas aqui, no en la UI:
 * <ul>
 *   <li>DENY por defecto: lo que no figura en la matriz esta denegado.</li>
 *   <li>Permisos reservados (editar el evento original) jamas se conceden.</li>
 *   <li>Prohibida la autoaprobacion: el decisor no puede ser el beneficiario.</li>
 *   <li>Ambito nunca ampliado: ASSIGNED usa el ambito que consta; sin asignacion,
 *       denegado.</li>
 *   <li>Pertenencia historica: se comprueba en la fecha del registro.</li>
 * </ul>
 */
@ApplicationScoped
public class AuthorizationService {

    private static final Set<Permission> APPROVALS =
            Set.of(Permission.CORRECTION_APPROVE, Permission.LEAVE_APPROVE);

    public Decision authorize(AuthContext ctx, Permission permission, Target target) {
        if (permission.reserved()) {
            return Decision.deny("permiso reservado: nunca concedido");
        }
        // Prohibicion absoluta de autoaprobacion (spec §5 y §8).
        if (APPROVALS.contains(permission)
                && ctx.employeeId() != null
                && ctx.employeeId().equals(target.employeeId())) {
            return Decision.deny("autoaprobacion prohibida: el decisor es el beneficiario");
        }

        for (RoleAssignment assignment : ctx.roles()) {
            Optional<Grant> grant = RolePermissionMatrix.grantFor(assignment.role(), permission);
            if (assignment.role() == RoleCode.PERSONALIZADO
                    && ctx.customPermissions().contains(permission)) {
                grant = Optional.of(Grant.of(assignment.scopeType()));
            }
            if (grant.isEmpty()) {
                continue;
            }
            Decision decision = evaluate(ctx, permission, target, assignment, grant.get());
            if (decision.allowed()) {
                return decision;
            }
        }
        return Decision.deny("sin permiso para " + permission.code());
    }

    /**
     * Ambitos efectivos del usuario para un permiso, aplicando las MISMAS reglas que
     * {@link #authorize}: matriz, ambito asignado, empleado vinculado, step-up y
     * delegacion. Sirve para filtrar listados en SQL.
     */
    public Set<ScopeGrant> scopesFor(AuthContext ctx, Permission permission) {
        Set<ScopeGrant> out = new LinkedHashSet<>();
        if (permission.reserved()) {
            return out;
        }
        for (RoleAssignment a : ctx.roles()) {
            Optional<Grant> grant = RolePermissionMatrix.grantFor(a.role(), permission);
            if (a.role() == RoleCode.PERSONALIZADO && ctx.customPermissions().contains(permission)) {
                grant = Optional.of(Grant.of(a.scopeType()));
            }
            if (grant.isEmpty()) {
                continue;
            }
            Grant g = grant.get();
            ScopeType eff = g.scope() == ScopeType.ASSIGNED ? a.scopeType() : g.scope();
            if (!withinAssigned(eff, a.scopeType())) {
                continue;
            }
            if (g.requiresLinkedEmployee() && (ctx.employeeId() == null || !ctx.employeeActive())) {
                continue;
            }
            if (g.requiresStepUp() && !ctx.stepUpAuthenticated()) {
                continue;
            }
            if (g.requiresDelegation()
                    && !ctx.hasDelegation(permission, a.scopeType(), a.scopeId())) {
                continue;
            }
            switch (eff) {
                case T -> out.add(new ScopeGrant(ScopeType.T, null));
                case P -> out.add(new ScopeGrant(ScopeType.P, null));
                case C, E, A -> {
                    // Un ambito de centro/equipo/autorizacion sin id concreto no concede nada.
                    if (a.scopeId() != null) {
                        out.add(new ScopeGrant(eff, a.scopeId()));
                    }
                }
                case ASSIGNED -> { }
            }
        }
        return out;
    }

    /** Ambitos de {@link #scopesFor} listos para construir condiciones SQL. */
    public ScopeSet scopeSet(AuthContext ctx, Permission permission) {
        Set<ScopeGrant> grants = scopesFor(ctx, permission);
        boolean all = false;
        boolean self = false;
        Set<UUID> centers = new LinkedHashSet<>();
        Set<UUID> teams = new LinkedHashSet<>();
        Set<UUID> authorized = new LinkedHashSet<>();
        for (ScopeGrant g : grants) {
            switch (g.type()) {
                case T -> all = true;
                case P -> self = true;
                case C -> centers.add(g.id());
                case E -> teams.add(g.id());
                case A -> authorized.add(g.id());
                case ASSIGNED -> { }
            }
        }
        UUID selfEmployee = self ? ctx.employeeId() : null;
        return new ScopeSet(all, centers, teams, selfEmployee, authorized,
                ctx.authorizationFrom(), ctx.authorizationToExcl());
    }

    private Decision evaluate(AuthContext ctx, Permission permission, Target target,
                              RoleAssignment assignment, Grant grant) {
        ScopeType effective = grant.scope() == ScopeType.ASSIGNED
                ? assignment.scopeType()
                : grant.scope();

        // El ambito concedido no puede exceder el ambito asignado al rol.
        if (!withinAssigned(effective, assignment.scopeType())) {
            return Decision.deny("ambito superior al asignado");
        }
        if (grant.requiresLinkedEmployee() && (ctx.employeeId() == null || !ctx.employeeActive())) {
            return Decision.deny("requiere empleado vinculado y activo");
        }
        if (grant.requiresStepUp() && !ctx.stepUpAuthenticated()) {
            return Decision.deny("requiere reautenticacion reforzada");
        }
        if (grant.requiresDelegation()
                && !ctx.hasDelegation(permission, assignment.scopeType(), assignment.scopeId())) {
            return Decision.deny("requiere delegacion explicita de " + permission.code());
        }
        if (!inScope(ctx, target, effective, assignment.scopeId())) {
            return Decision.deny("objetivo fuera de ambito");
        }
        return Decision.allow(effective);
    }

    /** Un permiso puede limitarse a un ambito inferior, nunca extenderse (§5). */
    private boolean withinAssigned(ScopeType effective, ScopeType assigned) {
        if (effective == assigned) {
            return true;
        }
        return switch (assigned) {
            case T -> true;                                  // empresa cubre todo
            case C -> effective == ScopeType.E || effective == ScopeType.P;
            case E -> effective == ScopeType.P;
            case P, A, ASSIGNED -> false;
        };
    }

    private boolean inScope(AuthContext ctx, Target target, ScopeType scope, UUID scopeId) {
        return switch (scope) {
            case T -> true;
            case P -> target.employeeId() != null
                    && target.employeeId().equals(ctx.employeeId());
            case C -> scopeId != null && target.centerIds().contains(scopeId);
            case E -> scopeId != null && target.teamIds().contains(scopeId);
            case A -> authorizationCovers(ctx, target);
            case ASSIGNED -> false;    // marcador: nunca es un ambito real
        };
    }

    private boolean authorizationCovers(AuthContext ctx, Target target) {
        if (ctx.authorizationFrom() == null || ctx.authorizationToExcl() == null) {
            return false;
        }
        boolean dateOk = !target.onDate().isBefore(ctx.authorizationFrom())
                && target.onDate().isBefore(ctx.authorizationToExcl());
        boolean centerOk = ctx.authorizedCenters().isEmpty()
                ? false
                : target.centerIds().stream().anyMatch(ctx.authorizedCenters()::contains);
        return dateOk && centerOk;
    }
}
