package local.jornada.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Sesion de jornada reconstruida desde la secuencia efectiva de eventos.
 * Las duraciones son siempre diferencias entre instantes UTC: nunca se restan
 * horas locales ni se aplica redondeo de calculo (spec §9.4).
 */
public final class WorkSession {

    private final Instant startedAt;
    private Instant endedAt;
    private final ZoneId zone;
    private final String centerId;
    private final List<Interval> paidBreaks = new ArrayList<>();
    private final List<Interval> unpaidBreaks = new ArrayList<>();

    WorkSession(Instant startedAt, ZoneId zone, String centerId) {
        this.startedAt = startedAt;
        this.zone = zone;
        this.centerId = centerId;
    }

    void close(Instant at) {
        this.endedAt = at;
    }

    void addBreak(Interval interval, boolean paid) {
        (paid ? paidBreaks : unpaidBreaks).add(interval);
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Optional<Instant> endedAt() {
        return Optional.ofNullable(endedAt);
    }

    public boolean open() {
        return endedAt == null;
    }

    public ZoneId zone() {
        return zone;
    }

    public String centerId() {
        return centerId;
    }

    public List<Interval> paidBreaks() {
        return List.copyOf(paidBreaks);
    }

    public List<Interval> unpaidBreaks() {
        return List.copyOf(unpaidBreaks);
    }

    /** Fecha local de inicio: agrupa la sesion para la vista "Mi jornada". */
    public LocalDate localStartDate() {
        return startedAt.atZone(zone).toLocalDate();
    }

    public long paidBreakSeconds() {
        return paidBreaks.stream().mapToLong(Interval::seconds).sum();
    }

    public long unpaidBreakSeconds() {
        return unpaidBreaks.stream().mapToLong(Interval::seconds).sum();
    }

    /**
     * Tiempo efectivo. Para una jornada abierta el valor es PROVISIONAL y se
     * calcula hasta {@code now}; nunca se asume la salida al fin del turno.
     */
    public long workedSeconds(Instant now) {
        Instant end = endedAt != null ? endedAt : now;
        if (end.isBefore(startedAt)) {
            return 0L;
        }
        long gross = Duration.between(startedAt, end).getSeconds();
        return Math.max(0L, gross - unpaidBreakSecondsWithin(end));
    }

    private long unpaidBreakSecondsWithin(Instant end) {
        Interval window = new Interval(startedAt, end);
        return unpaidBreaks.stream()
                .filter(window::overlaps)
                .mapToLong(b -> new Interval(
                        b.start().isBefore(startedAt) ? startedAt : b.start(),
                        b.end().isAfter(end) ? end : b.end()).seconds())
                .sum();
    }

    /** Tramos realmente trabajados: la sesion menos las pausas no remuneradas. */
    public List<Interval> workedIntervals(Instant now) {
        Instant end = endedAt != null ? endedAt : now;
        if (end.isBefore(startedAt)) {
            return List.of();
        }
        return new Interval(startedAt, end).minus(unpaidBreaks);
    }
}
