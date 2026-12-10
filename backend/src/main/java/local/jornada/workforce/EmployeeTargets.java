package local.jornada.workforce;

import local.jornada.authz.Target;
import local.jornada.common.Sql;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Carga el objetivo de autorizacion de un empleado: centros y equipos en una fecha. */
public final class EmployeeTargets {

    private EmployeeTargets() {
    }

    /**
     * Fecha de referencia para decidir el ambito: hoy para un empleado en activo y el
     * ultimo dia trabajado para una baja, de modo que RRHH/responsable del centro donde
     * trabajaba sigan viendo su historico sin ampliar el acceso a otros centros.
     */
    public static LocalDate referenceDate(Connection c, UUID employeeId, LocalDate today)
            throws SQLException {
        return Sql.one(c,
                "select case when exists (select 1 from employment_period where employee_id = ?"
                        + " and (end_date_excl is null or end_date_excl > ?)) then ?::date"
                        + " else coalesce((select max(end_date_excl) from employment_period"
                        + " where employee_id = ?) - 1, ?::date) end",
                rs -> rs.getObject(1, LocalDate.class), employeeId, today, today, employeeId, today)
                .orElse(today);
    }

    /** Vacio si el empleado no existe en el tenant activo (RLS). */
    public static Optional<Target> load(Connection c, UUID employeeId, LocalDate today)
            throws SQLException {
        if (Sql.count(c, "select count(*) from employee where id = ?", employeeId) == 0) {
            return Optional.empty();
        }
        LocalDate on = referenceDate(c, employeeId, today);
        Set<UUID> centers = new HashSet<>(Sql.query(c,
                "select center_id from center_assignment where employee_id = ? and from_date <= ?"
                        + " and (to_date_excl is null or to_date_excl > ?)",
                rs -> rs.getObject(1, UUID.class), employeeId, on, on));
        Set<UUID> teams = new HashSet<>(Sql.query(c,
                "select team_id from team_assignment where employee_id = ? and from_date <= ?"
                        + " and (to_date_excl is null or to_date_excl > ?)",
                rs -> rs.getObject(1, UUID.class), employeeId, on, on));
        return Optional.of(new Target(employeeId, centers, teams, on));
    }
}
