package local.jornada.workforce;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.Permission;
import local.jornada.authz.ScopeSet;
import local.jornada.authz.SqlFragment;
import local.jornada.authz.Target;
import local.jornada.common.Access;
import local.jornada.common.ApiException;
import local.jornada.common.AuditService;
import local.jornada.common.Page;
import local.jornada.common.Sql;
import local.jornada.licensing.LicenseService;
import local.jornada.tenancy.TenantTx;
import local.jornada.workforce.WorkforceDtos.*;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Centros, equipos y personal. Cada operacion: permiso + ambito (Access), cupo de
 * licencia bajo bloqueo del tenant, escritura y auditoria en UNA transaccion.
 */
@ApplicationScoped
public class WorkforceService {

    @Inject
    TenantTx tx;

    @Inject
    Access access;

    @Inject
    LicenseService licenses;

    @Inject
    AuditService audit;

    @Inject
    Clock clock;

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ================================================================== centros

    public List<CenterView> listCenters(AuthContext ctx, boolean includeArchived) {
        ScopeSet scope = access.scopes(ctx, Permission.DIRECTORY_READ);
        if (scope.isEmpty()) {
            throw new ApiException(403, "SIN_PERMISO", "no tienes permiso para esta accion");
        }
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            String status = includeArchived ? "" : " and c.status = 'ACTIVO'";
            if (scope.tenantWide()) {
                return Sql.query(c, "select c.id, c.code, c.name, c.tz, c.status from center c where true"
                        + status + " order by c.name", WorkforceService::center);
            }
            SqlFragment f = scope.employees("ca.employee_id", today());
            List<Object> params = new ArrayList<>(f.params());
            params.add(scope.centers());
            return Sql.query(c, "select distinct c.id, c.code, c.name, c.tz, c.status from center c"
                    + " left join center_assignment ca on ca.center_id = c.id and ca.from_date <= ?"
                    + " and (ca.to_date_excl is null or ca.to_date_excl > ?)"
                    + " where (" + f.sql() + " or c.id = any (?))" + status + " order by c.name",
                    WorkforceService::center, withDates(params, f.params().size()));
        });
    }

    /** Antepone las dos fechas del LEFT JOIN a los parametros del fragmento de ambito. */
    private Object[] withDates(List<Object> fragmentAndCenters, int fragmentParams) {
        List<Object> all = new ArrayList<>();
        all.add(today());
        all.add(today());
        all.addAll(fragmentAndCenters);
        return all.toArray();
    }

    private static CenterView center(java.sql.ResultSet rs) throws SQLException {
        return new CenterView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5));
    }

    public CenterView createCenter(AuthContext ctx, CenterCreate in) {
        access.require(ctx, Permission.CENTER_CONFIGURE);
        validateZone(in.tz());
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            licenses.assertCanAddCenter(c, ctx.tenantId(), today());
            if (Sql.count(c, "select count(*) from center where code = ?", in.code()) > 0) {
                throw new ApiException(409, "CENTRO_DUPLICADO", "ya existe un centro con ese codigo");
            }
            UUID id = UUID.randomUUID();
            Sql.update(c, "insert into center (tenant_id, id, code, name, tz) values (?, ?, ?, ?, ?)",
                    ctx.tenantId(), id, in.code(), in.name().trim(), in.tz());
            CenterView view = new CenterView(id, in.code(), in.name().trim(), in.tz(), "ACTIVO");
            audit.log(c, ctx, "center.create", "center", id, null, view, null);
            return view;
        });
    }

    public CenterView updateCenter(AuthContext ctx, UUID id, CenterUpdate in) {
        access.require(ctx, Permission.CENTER_CONFIGURE);
        validateZone(in.tz());
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            CenterView before = Sql.one(c, "select id, code, name, tz, status from center where id = ?",
                    WorkforceService::center, id).orElseThrow(ApiException::notFound);
            Sql.update(c, "update center set name = ?, tz = ? where id = ?", in.name().trim(), in.tz(), id);
            CenterView after = new CenterView(id, before.code(), in.name().trim(), in.tz(), before.status());
            audit.log(c, ctx, "center.update", "center", id, before, after, null);
            return after;
        });
    }

    /** Archiva, no elimina: un centro referenciado por historico no se borra (spec §6.3). */
    public CenterView archiveCenter(AuthContext ctx, UUID id) {
        access.require(ctx, Permission.CENTER_CONFIGURE);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            CenterView before = Sql.one(c, "select id, code, name, tz, status from center where id = ?",
                    WorkforceService::center, id).orElseThrow(ApiException::notFound);
            long staffed = Sql.count(c,
                    "select count(*) from center_assignment ca join employee e on e.id = ca.employee_id"
                            + " where ca.center_id = ? and ca.to_date_excl is null and e.status = 'ACTIVO'", id);
            if (staffed > 0) {
                throw new ApiException(409, "CENTRO_CON_PERSONAL",
                        "el centro tiene " + staffed + " empleados activos: trasladalos antes de archivarlo");
            }
            Sql.update(c, "update center set status = 'ARCHIVADO' where id = ?", id);
            CenterView after = new CenterView(id, before.code(), before.name(), before.tz(), "ARCHIVADO");
            audit.log(c, ctx, "center.archive", "center", id, before, after, null);
            return after;
        });
    }

    private static void validateZone(String tz) {
        try {
            ZoneId.of(tz);
        } catch (DateTimeException e) {
            throw ApiException.badRequest("ZONA_INVALIDA", "zona horaria IANA no valida");
        }
    }

    // ================================================================== equipos

    public List<TeamView> listTeams(AuthContext ctx, UUID centerId) {
        ScopeSet scope = access.scopes(ctx, Permission.DIRECTORY_READ);
        if (scope.isEmpty()) {
            throw new ApiException(403, "SIN_PERMISO", "no tienes permiso para esta accion");
        }
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            List<Object> params = new ArrayList<>();
            StringBuilder where = new StringBuilder("where t.status = 'ACTIVO'");
            if (centerId != null) {
                where.append(" and t.center_id = ?");
                params.add(centerId);
            }
            if (!scope.tenantWide()) {
                SqlFragment f = scope.employees("ta.employee_id", today());
                where.append(" and (t.center_id = any (?) or t.id = any (?) or t.id in"
                        + " (select ta.team_id from team_assignment ta where ").append(f.sql()).append("))");
                params.add(scope.centers());
                params.add(scope.teams());
                params.addAll(f.params());
            }
            return Sql.query(c, "select t.id, t.center_id, c.name, t.name, t.status from team t"
                    + " join center c on c.id = t.center_id " + where + " order by c.name, t.name",
                    rs -> new TeamView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getString(3), rs.getString(4), rs.getString(5)), params.toArray());
        });
    }

    public TeamView createTeam(AuthContext ctx, TeamCreate in) {
        access.require(ctx, Permission.CENTER_CONFIGURE);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            String centerName = Sql.one(c, "select name from center where id = ? and status = 'ACTIVO'",
                    rs -> rs.getString(1), in.centerId()).orElseThrow(ApiException::notFound);
            if (Sql.count(c, "select count(*) from team where center_id = ? and name = ?",
                    in.centerId(), in.name().trim()) > 0) {
                throw new ApiException(409, "EQUIPO_DUPLICADO", "ya existe un equipo con ese nombre en el centro");
            }
            UUID id = UUID.randomUUID();
            Sql.update(c, "insert into team (tenant_id, id, center_id, name) values (?, ?, ?, ?)",
                    ctx.tenantId(), id, in.centerId(), in.name().trim());
            TeamView view = new TeamView(id, in.centerId(), centerName, in.name().trim(), "ACTIVO");
            audit.log(c, ctx, "team.create", "team", id, null, view, null);
            return view;
        });
    }

    // ================================================================= empleados

    private static final String SUMMARY_SELECT =
            "select e.id, e.employee_code, e.display_name, e.status, c.id, c.name, t.id, t.name,"
                    + " exists (select 1 from membership m where m.employee_id = e.id and m.status = 'ACTIVA')"
                    + " from employee e"
                    + " left join center_assignment ca on ca.employee_id = e.id and ca.from_date <= ?"
                    + " and (ca.to_date_excl is null or ca.to_date_excl > ?)"
                    + " left join center c on c.id = ca.center_id"
                    + " left join team_assignment ta on ta.employee_id = e.id and ta.from_date <= ?"
                    + " and (ta.to_date_excl is null or ta.to_date_excl > ?)"
                    + " left join team t on t.id = ta.team_id";

    private static EmployeeSummary summary(java.sql.ResultSet rs) throws SQLException {
        return new EmployeeSummary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getObject(7, UUID.class), rs.getString(8), rs.getBoolean(9));
    }

    public Page<EmployeeSummary> listEmployees(AuthContext ctx, String q, String status,
                                               UUID centerId, UUID teamId, Integer page, Integer size) {
        ScopeSet scope = access.scopes(ctx, Permission.DIRECTORY_READ);
        if (scope.isEmpty()) {
            throw new ApiException(403, "SIN_PERMISO", "no tienes permiso para esta accion");
        }
        int pg = Page.clampPage(page);
        int sz = Page.clampSize(size);
        LocalDate today = today();
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            // El ambito se aplica en SQL ANTES de contar y paginar (spec §6.4).
            SqlFragment f = scope.employees("e.id", today);
            List<Object> where = new ArrayList<>(f.params());
            StringBuilder cond = new StringBuilder(" where " + f.sql());
            if (status != null && !status.isBlank()) {
                cond.append(" and e.status = ?");
                where.add(status);
            }
            if (q != null && !q.isBlank()) {
                cond.append(" and (e.display_name ilike ? or e.employee_code ilike ?)");
                String like = "%" + q.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                where.add(like);
                where.add(like);
            }
            if (centerId != null) {
                cond.append(" and ca.center_id = ?");
                where.add(centerId);
            }
            if (teamId != null) {
                cond.append(" and ta.team_id = ?");
                where.add(teamId);
            }
            List<Object> params = new ArrayList<>(List.of(today, today, today, today));
            params.addAll(where);
            long total = Sql.count(c, "select count(distinct e.id) from employee e"
                    + " left join center_assignment ca on ca.employee_id = e.id and ca.from_date <= ?"
                    + " and (ca.to_date_excl is null or ca.to_date_excl > ?)"
                    + " left join team_assignment ta on ta.employee_id = e.id and ta.from_date <= ?"
                    + " and (ta.to_date_excl is null or ta.to_date_excl > ?)" + cond,
                    params.toArray());
            List<Object> pageParams = new ArrayList<>(params);
            pageParams.add(sz);
            pageParams.add((long) pg * sz);
            List<EmployeeSummary> items = Sql.query(c, SUMMARY_SELECT + cond
                    + " order by e.display_name, e.id limit ? offset ?",
                    WorkforceService::summary, pageParams.toArray());
            return new Page<>(items, pg, sz, total);
        });
    }

    public EmployeeDetail getEmployee(AuthContext ctx, UUID id) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Target target = EmployeeTargets.load(c, id, today()).orElseThrow(ApiException::notFound);
            access.require(ctx, Permission.DIRECTORY_READ, target);
            LocalDate on = target.onDate();
            EmployeeSummary s = Sql.one(c, SUMMARY_SELECT + " where e.id = ?", WorkforceService::summary,
                    on, on, on, on, id).orElseThrow(ApiException::notFound);
            Integer minutes = null;
            String modality = null;
            var sched = Sql.one(c, "select weekly_minutes, modality from contract_schedule_version"
                    + " where employee_id = ? and effective_from <= ? order by effective_from desc limit 1",
                    rs -> new Object[]{(Integer) rs.getObject(1), rs.getString(2)}, id, on);
            if (sched.isPresent()) {
                minutes = (Integer) sched.get()[0];
                modality = (String) sched.get()[1];
            }
            // Las condiciones contractuales solo las ve quien puede editarlas.
            boolean mayContract = access.allowed(ctx, Permission.EMPLOYEE_CONTRACT_EDIT, target);
            List<EmploymentPeriodView> periods = Sql.query(c,
                    "select id, start_date, end_date_excl, end_reason from employment_period"
                            + " where employee_id = ? order by start_date desc",
                    rs -> new EmploymentPeriodView(rs.getObject(1, UUID.class),
                            rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class),
                            rs.getString(4)), id);
            return new EmployeeDetail(s, mayContract ? minutes : null, mayContract ? modality : null, periods);
        });
    }

    public EmployeeSummary createEmployee(AuthContext ctx, EmployeeCreate in) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            access.require(ctx, Permission.EMPLOYEE_MANAGE, new Target(null, Set.of(in.centerId()), Set.of(), in.startDate()));
            UUID id = hire(c, ctx, in);
            return Sql.one(c, SUMMARY_SELECT + " where e.id = ?", WorkforceService::summary,
                    today(), today(), today(), today(), id).orElseThrow();
        });
    }

    /** Alta completa dentro de una transaccion ya abierta (la reutiliza la importacion). */
    UUID hire(Connection c, AuthContext ctx, EmployeeCreate in) throws SQLException {
        if (in.startDate().isAfter(today().plusYears(1))) {
            throw ApiException.badRequest("FECHA_ALTA_INVALIDA", "la fecha de alta esta demasiado lejos");
        }
        licenses.assertCanAddEmployees(c, ctx.tenantId(), today(), 1);
        var existing = Sql.one(c, "select status from employee where employee_code = ?",
                rs -> rs.getString(1), in.code());
        if (existing.isPresent()) {
            throw new ApiException(409,
                    "BAJA".equals(existing.get()) ? "EMPLEADO_EN_BAJA" : "CODIGO_DUPLICADO",
                    "BAJA".equals(existing.get())
                            ? "ese codigo pertenece a un empleado de baja: usa la recontratacion"
                            : "ya existe un empleado con ese codigo");
        }
        String tz = centerZone(c, in.centerId());
        UUID teamId = validatedTeam(c, in.teamId(), in.centerId());
        UUID id = UUID.randomUUID();
        Sql.update(c, "insert into employee (tenant_id, id, employee_code, display_name) values (?, ?, ?, ?)",
                ctx.tenantId(), id, in.code(), in.displayName().trim());
        Sql.update(c, "insert into employment_period (tenant_id, id, employee_id, start_date) values (?, ?, ?, ?)",
                ctx.tenantId(), UUID.randomUUID(), id, in.startDate());
        Sql.update(c, "insert into center_assignment (tenant_id, id, employee_id, center_id, from_date)"
                + " values (?, ?, ?, ?, ?)", ctx.tenantId(), UUID.randomUUID(), id, in.centerId(), in.startDate());
        if (teamId != null) {
            Sql.update(c, "insert into team_assignment (tenant_id, id, employee_id, team_id, from_date)"
                    + " values (?, ?, ?, ?, ?)", ctx.tenantId(), UUID.randomUUID(), id, teamId, in.startDate());
        }
        Sql.update(c, "insert into contract_schedule_version (tenant_id, id, employee_id, effective_from,"
                        + " weekly_minutes, modality, tz, center_id, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                ctx.tenantId(), UUID.randomUUID(), id, in.startDate(), in.weeklyMinutes(),
                in.modality() == null ? "PRESENCIAL" : in.modality(), tz, in.centerId(), ctx.identityId());
        audit.log(c, ctx, "employee.hire", "employee", id, null,
                Map.of("code", in.code(), "centerId", in.centerId(), "startDate", in.startDate()), null);
        return id;
    }

    private String centerZone(Connection c, UUID centerId) throws SQLException {
        return Sql.one(c, "select tz from center where id = ? and status = 'ACTIVO'",
                rs -> rs.getString(1), centerId).orElseThrow(() ->
                ApiException.badRequest("CENTRO_INVALIDO", "el centro no existe o esta archivado"));
    }

    private UUID validatedTeam(Connection c, UUID teamId, UUID centerId) throws SQLException {
        if (teamId == null) {
            return null;
        }
        if (Sql.count(c, "select count(*) from team where id = ? and center_id = ? and status = 'ACTIVO'",
                teamId, centerId) == 0) {
            throw ApiException.badRequest("EQUIPO_INVALIDO", "el equipo no pertenece a ese centro");
        }
        return teamId;
    }

    // ============================================================ baja / reingreso

    public EmployeeSummary terminate(AuthContext ctx, UUID id, Terminate in) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Target target = EmployeeTargets.load(c, id, today()).orElseThrow(ApiException::notFound);
            access.require(ctx, Permission.EMPLOYEE_MANAGE, target);
            String status = Sql.one(c, "select status from employee where id = ? for update",
                    rs -> rs.getString(1), id).orElseThrow(ApiException::notFound);
            if (!"ACTIVO".equals(status)) {
                throw new ApiException(409, "YA_DE_BAJA", "el empleado ya esta de baja");
            }
            String state = Sql.one(c, "select state from employee_attendance_state where employee_id = ?",
                    rs -> rs.getString(1), id).orElse("FUERA");
            if (!"FUERA".equals(state)) {
                throw new ApiException(409, "JORNADA_ABIERTA",
                        "el empleado tiene una jornada abierta: ciérrala (o corrige) antes de la baja");
            }
            LocalDate endExcl = in.lastWorkingDay().plusDays(1);
            LocalDate start = Sql.one(c, "select start_date from employment_period where employee_id = ?"
                    + " and end_date_excl is null", rs -> rs.getObject(1, LocalDate.class), id)
                    .orElseThrow(() -> new ApiException(409, "SIN_PERIODO_VIGENTE", "no hay periodo de empleo abierto"));
            if (!endExcl.isAfter(start)) {
                throw ApiException.badRequest("FECHA_BAJA_INVALIDA", "el ultimo dia es anterior al alta");
            }
            Sql.update(c, "update employment_period set end_date_excl = ?, end_reason = ?"
                    + " where employee_id = ? and end_date_excl is null", endExcl, in.reason().trim(), id);
            Sql.update(c, "update employee set status = 'BAJA', updated_at = now() where id = ?", id);
            Sql.update(c, "update center_assignment set to_date_excl = ? where employee_id = ? and to_date_excl is null",
                    endExcl, id);
            Sql.update(c, "update team_assignment set to_date_excl = ? where employee_id = ? and to_date_excl is null",
                    endExcl, id);
            // Se deshabilitan las credenciales de fichaje; los eventos NO se tocan (spec §3).
            Sql.update(c, "update employee_pin set retired_at = now() where employee_id = ? and retired_at is null", id);
            audit.log(c, ctx, "employee.terminate", "employee", id, Map.of("status", "ACTIVO"),
                    Map.of("status", "BAJA", "lastWorkingDay", in.lastWorkingDay()), in.reason().trim());
            return Sql.one(c, SUMMARY_SELECT + " where e.id = ?", WorkforceService::summary,
                    today(), today(), today(), today(), id).orElseThrow();
        });
    }

    public EmployeeSummary rehire(AuthContext ctx, UUID id, Rehire in) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Target target = EmployeeTargets.load(c, id, today()).orElseThrow(ApiException::notFound);
            // Para reincorporar se necesita permiso sobre el centro de DESTINO.
            access.require(ctx, Permission.EMPLOYEE_MANAGE,
                    new Target(id, Set.of(in.centerId()), Set.of(), in.startDate()));
            String status = Sql.one(c, "select status from employee where id = ? for update",
                    rs -> rs.getString(1), id).orElseThrow(ApiException::notFound);
            if (!"BAJA".equals(status)) {
                throw new ApiException(409, "NO_ESTA_DE_BAJA", "solo se puede reincorporar a un empleado de baja");
            }
            LocalDate lastEnd = Sql.one(c, "select max(end_date_excl) from employment_period where employee_id = ?",
                    rs -> rs.getObject(1, LocalDate.class), id).orElse(null);
            if (lastEnd != null && in.startDate().isBefore(lastEnd)) {
                throw ApiException.badRequest("FECHA_SOLAPADA", "la reincorporacion no puede empezar antes de la baja anterior");
            }
            licenses.assertCanAddEmployees(c, ctx.tenantId(), today(), 1);
            String tz = centerZone(c, in.centerId());
            UUID teamId = validatedTeam(c, in.teamId(), in.centerId());
            Sql.update(c, "update employee set status = 'ACTIVO', updated_at = now() where id = ?", id);
            // Nuevo periodo vinculado al MISMO empleado: el historico queda intacto.
            Sql.update(c, "insert into employment_period (tenant_id, id, employee_id, start_date) values (?, ?, ?, ?)",
                    ctx.tenantId(), UUID.randomUUID(), id, in.startDate());
            Sql.update(c, "insert into center_assignment (tenant_id, id, employee_id, center_id, from_date)"
                    + " values (?, ?, ?, ?, ?)", ctx.tenantId(), UUID.randomUUID(), id, in.centerId(), in.startDate());
            if (teamId != null) {
                Sql.update(c, "insert into team_assignment (tenant_id, id, employee_id, team_id, from_date)"
                        + " values (?, ?, ?, ?, ?)", ctx.tenantId(), UUID.randomUUID(), id, teamId, in.startDate());
            }
            Sql.update(c, "insert into contract_schedule_version (tenant_id, id, employee_id, effective_from,"
                            + " weekly_minutes, tz, center_id, created_by) values (?, ?, ?, ?, ?, ?, ?, ?)"
                            + " on conflict (tenant_id, employee_id, effective_from) do nothing",
                    ctx.tenantId(), UUID.randomUUID(), id, in.startDate(), in.weeklyMinutes(), tz, in.centerId(),
                    ctx.identityId());
            audit.log(c, ctx, "employee.rehire", "employee", id, Map.of("status", "BAJA"),
                    Map.of("status", "ACTIVO", "startDate", in.startDate(), "centerId", in.centerId()), null);
            return Sql.one(c, SUMMARY_SELECT + " where e.id = ?", WorkforceService::summary,
                    today(), today(), today(), today(), id).orElseThrow();
        });
    }

    public EmployeeSummary transfer(AuthContext ctx, UUID id, Transfer in) {
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Target current = EmployeeTargets.load(c, id, today()).orElseThrow(ApiException::notFound);
            // Hay que poder gestionar tanto el centro de origen como el de destino.
            access.require(ctx, Permission.EMPLOYEE_ASSIGN, current);
            access.require(ctx, Permission.EMPLOYEE_ASSIGN, new Target(id, Set.of(in.centerId()), Set.of(), in.effectiveDate()));
            String status = Sql.one(c, "select status from employee where id = ? for update",
                    rs -> rs.getString(1), id).orElseThrow(ApiException::notFound);
            if (!"ACTIVO".equals(status)) {
                throw new ApiException(409, "EMPLEADO_DE_BAJA", "no se puede trasladar a un empleado de baja");
            }
            // Una sesion abierta no se mueve de centro: hay que cerrarla antes (spec §8).
            String state = Sql.one(c, "select state from employee_attendance_state where employee_id = ?",
                    rs -> rs.getString(1), id).orElse("FUERA");
            if (!"FUERA".equals(state)) {
                throw new ApiException(409, "JORNADA_ABIERTA", "cierra la jornada abierta antes del traslado");
            }
            centerZone(c, in.centerId());
            UUID teamId = validatedTeam(c, in.teamId(), in.centerId());
            LocalDate eff = in.effectiveDate();
            // Cierra la asignacion vigente en la fecha efectiva y abre la nueva (historico por intervalos).
            Sql.update(c, "update center_assignment set to_date_excl = ? where employee_id = ?"
                    + " and from_date < ? and (to_date_excl is null or to_date_excl > ?)", eff, id, eff, eff);
            Sql.update(c, "update team_assignment set to_date_excl = ? where employee_id = ?"
                    + " and from_date < ? and (to_date_excl is null or to_date_excl > ?)", eff, id, eff, eff);
            Sql.update(c, "insert into center_assignment (tenant_id, id, employee_id, center_id, from_date)"
                    + " values (?, ?, ?, ?, ?)", ctx.tenantId(), UUID.randomUUID(), id, in.centerId(), eff);
            if (teamId != null) {
                Sql.update(c, "insert into team_assignment (tenant_id, id, employee_id, team_id, from_date)"
                        + " values (?, ?, ?, ?, ?)", ctx.tenantId(), UUID.randomUUID(), id, teamId, eff);
            }
            audit.log(c, ctx, "employee.transfer", "employee", id, Map.of("centers", current.centerIds()),
                    Map.of("centerId", in.centerId(), "effectiveDate", eff), in.reason().trim());
            return Sql.one(c, SUMMARY_SELECT + " where e.id = ?", WorkforceService::summary,
                    today(), today(), today(), today(), id).orElseThrow();
        });
    }
}
