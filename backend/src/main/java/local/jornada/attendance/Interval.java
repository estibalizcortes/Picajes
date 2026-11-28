package local.jornada.attendance;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Intervalo cerrado-abierto [start, end) en instantes UTC. */
public record Interval(Instant start, Instant end) {

    public Interval {
        if (start == null || end == null) {
            throw new IllegalArgumentException("intervalo con extremo nulo");
        }
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("intervalo invertido: " + start + " > " + end);
        }
    }

    public long seconds() {
        return Duration.between(start, end).getSeconds();
    }

    public boolean overlaps(Interval other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    /** Resta una lista de intervalos a este, devolviendo los trozos restantes. */
    public List<Interval> minus(List<Interval> holes) {
        List<Interval> result = new ArrayList<>();
        List<Interval> sorted = holes.stream()
                .filter(this::overlaps)
                .sorted((a, b) -> a.start.compareTo(b.start))
                .toList();
        Instant cursor = start;
        for (Interval hole : sorted) {
            Instant hs = hole.start.isBefore(cursor) ? cursor : hole.start;
            Instant he = hole.end.isAfter(end) ? end : hole.end;
            if (cursor.isBefore(hs)) {
                result.add(new Interval(cursor, hs));
            }
            if (he.isAfter(cursor)) {
                cursor = he;
            }
        }
        if (cursor.isBefore(end)) {
            result.add(new Interval(cursor, end));
        }
        return result;
    }
}
