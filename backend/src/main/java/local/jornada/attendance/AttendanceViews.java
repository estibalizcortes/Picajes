package local.jornada.attendance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Vistas de lectura del registro horario. Siempre distinguen original de efectivo. */
public final class AttendanceViews {

    private AttendanceViews() {
    }

    public record EventView(UUID id, UUID employeeId, String employeeName, String action, Instant at,
                            String tz, String source, UUID centerId, String centerName) {
    }

    public record SessionView(Instant start, Instant end, boolean open, long workedSeconds,
                              long unpaidBreakSeconds, long paidBreakSeconds, UUID centerId,
                              String centerName, String tz) {
    }

    /**
     * Un dia local. {@code workedSeconds} reparte los tramos por dia local (informe de
     * periodo); las sesiones se agrupan por su fecha local de INICIO (vista de jornada).
     */
    public record DayView(LocalDate date, List<SessionView> sessions, long workedSeconds,
                          List<EventView> events) {
    }

    public record HistoryView(UUID employeeId, String employeeName, LocalDate from, LocalDate to,
                              List<DayView> days, long totalSeconds, boolean provisional,
                              List<String> warnings) {
    }

    public record CenterRef(UUID id, String name, String tz) {
    }

    public record MeView(UUID employeeId, String employeeName, String state, EventView lastEvent,
                         UUID openCenterId, List<CenterRef> centers, long workedSecondsToday,
                         List<String> nextActions, Instant serverTime) {
    }
}
