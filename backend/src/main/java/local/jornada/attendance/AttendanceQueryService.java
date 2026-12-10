package local.jornada.attendance;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.attendance.AttendanceViews.*;
import local.jornada.authz.AuthContext;
import local.jornada.authz.Permission;
import local.jornada.authz.ScopeSet;
import local.jornada.authz.SqlFragment;
import local.jornada.common.Access;
import local.jornada.common.ApiException;
import local.jornada.common.Page;
import local.jornada.common.Sql;
import local.jornada.tenancy.TenantTx;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Lecturas del registro horario. El ambito se aplica en SQL con la pertenencia del
 * empleado EN LA FECHA DEL REGISTRO (spec §5): un traslado no concede acceso
 * retroactivo al centro anterior.
 */
@ApplicationScoped
public class AttendanceQueryService {

    /** Fecha laboral local del evento, expresion constante del codigo. */
    private static final String LOCAL_DATE = "(pe.occurred_at at time zone pe.center_tz)::date";

    private static final String EVENT_SELECT =
            "select pe.id, pe.employee_id, e.display_name, pe.action, pe.occurred_at, pe.center_tz,"
                    + " pe.source, pe.center_id, c.name from punch_event pe"
                    + " join employee e on e.id = pe.employee_id join center c on c.id = pe.center_id";

    @Inject
    TenantTx tx;

    @Inject
    Access access;

    @Inject
    Clock clock;

    private static EventView event(java.sql.ResultSet rs) throws SQLException {
        return new EventView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7),
                rs.getObject(8, UUID.class), rs.getString(9));
    }

    // ================================================================== "Mi jornada"

    public MeView me(AuthContext ctx) {
        if (ctx.employeeId() == null || !ctx.employeeActive()) {
            throw new ApiException(409, "SIN_EMPLEADO_ACTIVO", "tu cuenta no esta vinculada a un empleado en activo");
        }
        access.require(ctx, Permission.ATTENDANCE_PUNCH);
        LocalDate today = LocalDate.now(clock);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            String name = Sql.one(c, "select display_name from employee where id = ?",
                    rs -> rs.getString(1), ctx.employeeId()).orElseThrow(ApiException::notFound);
            Object[] st = Sql.one(c, "select state, open_center_id, last_event_id from employee_attendance_state"
                            + " where employee_id = ?",
                    rs -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)},
                    ctx.employeeId()).orElse(new Object[]{"FUERA", null, null});
            AttendanceState state = AttendanceState.valueOf((String) st[0]);
            EventView last = st[2] == null ? null : Sql.one(c, EVENT_SELECT + " where pe.id = ?",
                    AttendanceQueryService::event, st[2]).orElse(null);
            List<CenterRef> centers = Sql.query(c,
                    "select distinct c.id, c.name, c.tz from center_assignment ca join center c on c.id = ca.center_id"
                            + " where ca.employee_id = ? and c.status = 'ACTIVO' and ca.from_date <= ?"
                            + " and (ca.to_date_excl is null or ca.to_date_excl > ?) order by c.name",
                    rs -> new CenterRef(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)),
                    ctx.employeeId(), today, today);
            long worked = todaySeconds(c, ctx.employeeId());
            List<String> next = new ArrayList<>();
            for (PunchAction a : PunchAction.values()) {
                if (AttendanceStateMachine.isValid(state, a)) {
                    next.add(a.name());
                }
            }
            return new MeView(ctx.employeeId(), name, state.name(), last, (UUID) st[1], centers, worked,
                    next, clock.instant());
        });
    }

    private long todaySeconds(Connection c, UUID employeeId) throws SQLException {
        Instant now = clock.instant();
        List<WorkTimeCalculator.EffectiveEvent> events = effectiveEvents(c, employeeId,
                now.minusSeconds(3L * 86400), now.plusSeconds(86400), new ArrayList<>());
        List<WorkSession> sessions = tolerantSessions(events, new ArrayList<>());
        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, now);
        ZoneId zone = sessions.isEmpty() ? ZoneOffset.UTC : sessions.get(sessions.size() - 1).zone();
        return byDay.getOrDefault(now.atZone(zone).toLocalDate(), 0L);
    }

    // ================================================================== historial

    public HistoryView history(AuthContext ctx, UUID employeeId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || from.plusDays(93).isBefore(to)) {
            throw ApiException.badRequest("RANGO_INVALIDO", "indica un rango de fechas valido (maximo 93 dias)");
        }
        UUID target = employeeId == null ? ctx.employeeId() : employeeId;
        if (target == null) {
            throw new ApiException(409, "SIN_EMPLEADO_ACTIVO", "tu cuenta no esta vinculada a un empleado");
        }
        access.require(ctx, Permission.ATTENDANCE_READ);
        ScopeSet scope = access.scopes(ctx, Permission.ATTENDANCE_READ);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            String name = Sql.one(c, "select display_name from employee where id = ?", rs -> rs.getString(1), target)
                    .orElseThrow(ApiException::notFound);
            // Margen de un dia a cada lado para no partir sesiones que cruzan medianoche.
            Instant lo = from.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant hi = to.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant();
            SqlFragment f = scope.employees("pe.employee_id", LOCAL_DATE);
            List<Object> params = new ArrayList<>(List.of(target, lo, hi));
            params.addAll(f.params());
            List<EventView> visible = Sql.query(c, EVENT_SELECT + " where pe.employee_id = ? and pe.occurred_at >= ?"
                    + " and pe.occurred_at < ? and " + f.sql() + " order by pe.occurred_at, pe.sequence_no",
                    AttendanceQueryService::event, params.toArray());
            if (visible.isEmpty() && !scope.tenantWide()
                    && Sql.count(c, "select count(*) from employee where id = ?", target) == 0) {
                throw ApiException.notFound();
            }
            return buildHistory(c, target, name, from, to, visible);
        });
    }

    private HistoryView buildHistory(Connection c, UUID employeeId, String name, LocalDate from, LocalDate to,
                                     List<EventView> events) throws SQLException {
        boolean paid = Sql.one(c, "select break_paid_default from contract_schedule_version where employee_id = ?"
                        + " order by effective_from desc limit 1", rs -> rs.getBoolean(1), employeeId).orElse(false);
        List<WorkTimeCalculator.EffectiveEvent> effective = new ArrayList<>();
        for (EventView e : events) {
            effective.add(new WorkTimeCalculator.EffectiveEvent(e.at(), PunchAction.valueOf(e.action()),
                    e.centerId().toString(), ZoneId.of(e.tz()), paid));
        }
        List<String> warnings = new ArrayList<>();
        List<WorkSession> sessions = tolerantSessions(effective, warnings);
        Instant now = clock.instant();
        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, now);
        Map<UUID, String> centerNames = new java.util.HashMap<>();
        events.forEach(e -> centerNames.put(e.centerId(), e.centerName()));

        Map<LocalDate, List<SessionView>> sessionsByDay = new TreeMap<>();
        boolean provisional = false;
        for (WorkSession s : sessions) {
            LocalDate d = s.localStartDate();
            if (d.isBefore(from) || d.isAfter(to)) {
                continue;
            }
            provisional |= s.open();
            UUID centerId = UUID.fromString(s.centerId());
            sessionsByDay.computeIfAbsent(d, k -> new ArrayList<>()).add(new SessionView(s.startedAt(),
                    s.endedAt().orElse(null), s.open(), s.workedSeconds(now), s.unpaidBreakSeconds(),
                    s.paidBreakSeconds(), centerId, centerNames.get(centerId), s.zone().getId()));
        }
        Map<LocalDate, List<EventView>> eventsByDay = new TreeMap<>();
        for (EventView e : events) {
            LocalDate d = e.at().atZone(ZoneId.of(e.tz())).toLocalDate();
            if (!d.isBefore(from) && !d.isAfter(to)) {
                eventsByDay.computeIfAbsent(d, k -> new ArrayList<>()).add(e);
            }
        }
        List<DayView> days = new ArrayList<>();
        long total = 0;
        for (LocalDate d = to; !d.isBefore(from); d = d.minusDays(1)) {
            long secs = byDay.getOrDefault(d, 0L);
            List<SessionView> ss = sessionsByDay.getOrDefault(d, List.of());
            List<EventView> es = eventsByDay.getOrDefault(d, List.of());
            if (secs > 0 || !ss.isEmpty() || !es.isEmpty()) {
                days.add(new DayView(d, ss, secs, es));
                total += secs;
            }
        }
        return new HistoryView(employeeId, name, from, to, days, total, provisional, warnings);
    }

    /**
     * Reconstruye sesiones sin lanzar: descarta eventos iniciales de una sesion que empezo
     * antes de la ventana y, si la secuencia es incoherente, avisa en vez de ocultar datos.
     */
    private List<WorkSession> tolerantSessions(List<WorkTimeCalculator.EffectiveEvent> events, List<String> warnings) {
        int start = 0;
        while (start < events.size() && events.get(start).action() != PunchAction.ENTRADA) {
            start++;
        }
        List<WorkTimeCalculator.EffectiveEvent> usable = events.subList(start, events.size());
        try {
            return WorkTimeCalculator.buildSessions(usable);
        } catch (InvalidTransitionException e) {
            warnings.add("SECUENCIA_INVALIDA");
            return List.of();
        }
    }

    private List<WorkTimeCalculator.EffectiveEvent> effectiveEvents(Connection c, UUID employeeId, Instant lo,
                                                                    Instant hi, List<String> unused) throws SQLException {
        boolean paid = Sql.one(c, "select break_paid_default from contract_schedule_version where employee_id = ?"
                        + " order by effective_from desc limit 1", rs -> rs.getBoolean(1), employeeId).orElse(false);
        return Sql.query(c, "select action, occurred_at, center_tz, center_id from punch_event"
                        + " where employee_id = ? and occurred_at >= ? and occurred_at < ?"
                        + " order by occurred_at, sequence_no",
                rs -> new WorkTimeCalculator.EffectiveEvent(rs.getTimestamp(2).toInstant(),
                        PunchAction.valueOf(rs.getString(1)), rs.getObject(4, UUID.class).toString(),
                        ZoneId.of(rs.getString(3)), paid), employeeId, lo, hi);
    }

    // ================================================================= fichajes (ambito)

    public Page<EventView> events(AuthContext ctx, LocalDate from, LocalDate to, UUID employeeId, UUID centerId,
                                  Integer page, Integer size) {
        access.require(ctx, Permission.ATTENDANCE_READ);
        ScopeSet scope = access.scopes(ctx, Permission.ATTENDANCE_READ);
        LocalDate today = LocalDate.now(clock);
        LocalDate f = from == null ? today.minusDays(7) : from;
        LocalDate t = to == null ? today : to;
        if (t.isBefore(f) || f.plusDays(93).isBefore(t)) {
            throw ApiException.badRequest("RANGO_INVALIDO", "indica un rango de fechas valido (maximo 93 dias)");
        }
        int pg = Page.clampPage(page);
        int sz = Page.clampSize(size);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            SqlFragment sf = scope.employees("pe.employee_id", LOCAL_DATE);
            List<Object> params = new ArrayList<>();
            StringBuilder where = new StringBuilder(" where " + LOCAL_DATE + " >= ? and " + LOCAL_DATE + " <= ? and ")
                    .append(sf.sql());
            params.add(f);
            params.add(t);
            params.addAll(sf.params());
            if (employeeId != null) {
                where.append(" and pe.employee_id = ?");
                params.add(employeeId);
            }
            if (centerId != null) {
                where.append(" and pe.center_id = ?");
                params.add(centerId);
            }
            long total = Sql.count(c, "select count(*) from punch_event pe" + where, params.toArray());
            List<Object> pp = new ArrayList<>(params);
            pp.add(sz);
            pp.add((long) pg * sz);
            List<EventView> items = Sql.query(c, EVENT_SELECT + where
                    + " order by pe.occurred_at desc, pe.sequence_no desc limit ? offset ?",
                    AttendanceQueryService::event, pp.toArray());
            return new Page<>(items, pg, sz, total);
        });
    }
}
