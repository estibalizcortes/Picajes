package local.jornada.authz;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Conjunto de ambitos efectivos de un usuario para UN permiso, listo para filtrar
 * en SQL. Los resultados fuera de ambito se ocultan ANTES de paginar o agregar
 * (spec §6.4): nunca se trae todo para filtrar despues en memoria.
 *
 * <p>Las subconsultas de pertenencia usan las asignaciones HISTORICAS de centro y
 * equipo en la fecha del registro: un traslado no concede acceso retroactivo al
 * centro anterior ni retira el que se tuvo cuando ocurrio el registro (spec §5).
 */
public record ScopeSet(boolean tenantWide,
                       Set<UUID> centers,
                       Set<UUID> teams,
                       UUID selfEmployee,
                       Set<UUID> authorizedCenters,
                       LocalDate authFrom,
                       LocalDate authToExcl) {

    public static ScopeSet empty() {
        return new ScopeSet(false, Set.of(), Set.of(), null, Set.of(), null, null);
    }

    public boolean isEmpty() {
        return !tenantWide && centers.isEmpty() && teams.isEmpty() && selfEmployee == null
                && authorizedCenters.isEmpty();
    }

    /** Igual, para "a fecha de hoy" con el reloj de la aplicacion (un LocalDate no puede inyectar SQL). */
    public SqlFragment employees(String employeeColumn, LocalDate onDate) {
        return employees(employeeColumn, "date '" + onDate + "'");
    }

    /**
     * Condicion sobre una columna de empleado.
     *
     * @param employeeColumn expresion SQL de la columna (constante del codigo, nunca del usuario)
     * @param dateExpr       expresion SQL de la fecha laboral del registro (idem)
     */
    public SqlFragment employees(String employeeColumn, String dateExpr) {
        if (tenantWide) {
            return SqlFragment.all();
        }
        List<String> parts = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (!centers.isEmpty()) {
            parts.add(employeeColumn + " in (select ca.employee_id from center_assignment ca"
                    + " where ca.center_id = any (?) and ca.from_date <= " + dateExpr
                    + " and (ca.to_date_excl is null or ca.to_date_excl > " + dateExpr + "))");
            params.add(centers);
        }
        if (!teams.isEmpty()) {
            parts.add(employeeColumn + " in (select ta.employee_id from team_assignment ta"
                    + " where ta.team_id = any (?) and ta.from_date <= " + dateExpr
                    + " and (ta.to_date_excl is null or ta.to_date_excl > " + dateExpr + "))");
            params.add(teams);
        }
        if (selfEmployee != null) {
            parts.add(employeeColumn + " = ?");
            params.add(selfEmployee);
        }
        if (!authorizedCenters.isEmpty() && authFrom != null && authToExcl != null) {
            parts.add("(" + employeeColumn + " in (select ca.employee_id from center_assignment ca"
                    + " where ca.center_id = any (?) and ca.from_date <= " + dateExpr
                    + " and (ca.to_date_excl is null or ca.to_date_excl > " + dateExpr + "))"
                    + " and " + dateExpr + " >= ? and " + dateExpr + " < ?)");
            params.add(authorizedCenters);
            params.add(authFrom);
            params.add(authToExcl);
        }
        if (parts.isEmpty()) {
            return SqlFragment.none();
        }
        return new SqlFragment("(" + String.join(" or ", parts) + ")", params);
    }
}
