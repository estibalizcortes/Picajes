package local.jornada.users;

import local.jornada.authz.RoleCode;
import local.jornada.authz.ScopeType;
import local.jornada.common.ApiException;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Reglas de validez de una concesion de rol: ambito permitido por rol, identificador
 * obligatorio y periodo para los terceros acreditados (spec §4, §5, §6.5).
 */
public final class RoleRules {

    private RoleRules() {
    }

    /** Roles que exigen segundo factor: todos salvo TRABAJADOR (spec §2). */
    public static boolean requiresMfa(RoleCode role) {
        return role != RoleCode.TRABAJADOR;
    }

    /** Terceros: no consumen plaza de empleado y su acceso es acotado y revocable. */
    public static boolean isExternal(RoleCode role) {
        return role == RoleCode.ASESORIA_EXTERNA || role == RoleCode.RLT || role == RoleCode.AUDITOR_INSPECCION;
    }

    public static void validate(RoleCode role, ScopeType scope, UUID scopeId, LocalDate from, LocalDate toExcl) {
        Set<ScopeType> allowed = switch (role) {
            case EMPRESA_ADMIN -> Set.of(ScopeType.T);
            case RRHH, DIRECCION_LECTURA -> Set.of(ScopeType.T, ScopeType.C);
            case PLANIFICADOR -> Set.of(ScopeType.C, ScopeType.E);
            case RESPONSABLE_CENTRO -> Set.of(ScopeType.C);
            case SUPERVISOR -> Set.of(ScopeType.E);
            case TRABAJADOR -> Set.of(ScopeType.P);
            case ASESORIA_EXTERNA, RLT, AUDITOR_INSPECCION -> Set.of(ScopeType.A);
            case PERSONALIZADO -> Set.of(ScopeType.T, ScopeType.C, ScopeType.E);
        };
        if (!allowed.contains(scope)) {
            throw ApiException.badRequest("AMBITO_INVALIDO", role + " no admite el ambito " + scope);
        }
        boolean needsId = scope == ScopeType.C || scope == ScopeType.E || scope == ScopeType.A;
        if (needsId && scopeId == null) {
            throw ApiException.badRequest("AMBITO_SIN_ID", "el ambito " + scope + " exige indicar el centro o equipo");
        }
        if (!needsId && scopeId != null) {
            throw ApiException.badRequest("AMBITO_CON_ID", "el ambito " + scope + " no lleva identificador");
        }
        if (isExternal(role)) {
            if (from == null || toExcl == null || !toExcl.isAfter(from)) {
                throw ApiException.badRequest("PERIODO_OBLIGATORIO",
                        "un acceso de tercero necesita periodo de inicio y fin (fin posterior al inicio)");
            }
        }
    }
}
