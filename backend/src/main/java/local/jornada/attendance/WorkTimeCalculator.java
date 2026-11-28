package local.jornada.attendance;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reconstruye sesiones de jornada a partir de la secuencia efectiva de eventos
 * (originales + correcciones aprobadas). Funcion pura: no toca BD ni reloj del
 * sistema; el instante "ahora" se pasa como parametro para jornadas abiertas.
 *
 * <p>Invariantes (spec §9.4): duracion = diferencia de instantes UTC; la pausa
 * no remunerada se excluye y la remunerada se incluye; una jornada abierta da
 * total provisional; el redondeo es solo de presentacion.
 */
public final class WorkTimeCalculator {

    /** Evento de la secuencia efectiva, ya ordenado por instante. */
    public record EffectiveEvent(Instant at, PunchAction action, String centerId, ZoneId centerZone,
                                 boolean breakPaid) {
    }

    private WorkTimeCalculator() {
    }

    /**
     * @throws InvalidTransitionException si la secuencia es incoherente; quien
     *         llama decide si eso es una incidencia SECUENCIA_INVALIDA o un error.
     */
    public static List<WorkSession> buildSessions(List<EffectiveEvent> events) {
        List<WorkSession> sessions = new ArrayList<>();
        AttendanceState state = AttendanceState.FUERA;
        WorkSession current = null;
        Instant breakStart = null;
        boolean breakPaid = false;

        for (EffectiveEvent event : events) {
            AttendanceStateMachine.Transition transition =
                    AttendanceStateMachine.apply(state, event.action());

            switch (event.action()) {
                case ENTRADA -> {
                    current = new WorkSession(event.at(), event.centerZone(), event.centerId());
                    sessions.add(current);
                }
                case INICIO_PAUSA -> {
                    breakStart = event.at();
                    breakPaid = event.breakPaid();
                }
                case FIN_PAUSA -> {
                    current.addBreak(new Interval(breakStart, event.at()), breakPaid);
                    breakStart = null;
                }
                case SALIDA -> {
                    // PAUSA + SALIDA cierra la pausa en la hora real de salida,
                    // sin inventar un evento FIN_PAUSA (spec §8).
                    if (transition.closesBreakAtExit() && breakStart != null) {
                        current.addBreak(new Interval(breakStart, event.at()), breakPaid);
                        breakStart = null;
                    }
                    current.close(event.at());
                    current = null;
                }
            }
            state = transition.newState();
        }
        return sessions;
    }

    /**
     * Reparte el tiempo trabajado por dia local, para informes de periodo.
     * Evita el doble conteo de la vista por "fecha local de inicio": una sesion
     * nocturna aporta minutos a dos dias distintos.
     */
    public static Map<LocalDate, Long> secondsByLocalDay(List<WorkSession> sessions, Instant now) {
        Map<LocalDate, Long> byDay = new LinkedHashMap<>();
        for (WorkSession session : sessions) {
            for (Interval worked : session.workedIntervals(now)) {
                splitByLocalDay(worked, session.zone(), byDay);
            }
        }
        return byDay;
    }

    private static void splitByLocalDay(Interval interval, ZoneId zone, Map<LocalDate, Long> acc) {
        Instant cursor = interval.start();
        while (cursor.isBefore(interval.end())) {
            LocalDate day = cursor.atZone(zone).toLocalDate();
            Instant nextMidnight = day.plusDays(1).atStartOfDay(zone).toInstant();
            Instant segmentEnd = nextMidnight.isBefore(interval.end()) ? nextMidnight : interval.end();
            acc.merge(day, new Interval(cursor, segmentEnd).seconds(), Long::sum);
            cursor = segmentEnd;
        }
    }

    /** Minutos en franja nocturna configurada. No calcula plus salarial alguno. */
    public static long nightSeconds(List<WorkSession> sessions, Instant now,
                                    java.time.LocalTime from, java.time.LocalTime to) {
        long total = 0L;
        for (WorkSession session : sessions) {
            for (Interval worked : session.workedIntervals(now)) {
                total += nightSecondsOf(worked, session.zone(), from, to);
            }
        }
        return total;
    }

    private static long nightSecondsOf(Interval interval, ZoneId zone,
                                       java.time.LocalTime from, java.time.LocalTime to) {
        long total = 0L;
        LocalDate day = interval.start().atZone(zone).toLocalDate().minusDays(1);
        LocalDate last = interval.end().atZone(zone).toLocalDate();
        while (!day.isAfter(last)) {
            Instant nightStart = day.atTime(from).atZone(zone).toInstant();
            LocalDate endDay = to.isAfter(from) ? day : day.plusDays(1);
            Instant nightEnd = endDay.atTime(to).atZone(zone).toInstant();
            Interval night = new Interval(nightStart, nightEnd);
            if (night.overlaps(interval)) {
                Instant s = night.start().isAfter(interval.start()) ? night.start() : interval.start();
                Instant e = night.end().isBefore(interval.end()) ? night.end() : interval.end();
                total += new Interval(s, e).seconds();
            }
            day = day.plusDays(1);
        }
        return total;
    }
}
