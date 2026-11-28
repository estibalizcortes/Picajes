package local.jornada.attendance;

import java.time.Instant;
import java.util.UUID;

/** Confirmacion de servidor. La UI no muestra exito antes de recibirla (§6.1). */
public record PunchResponse(UUID eventId,
                            AttendanceState state,
                            Instant occurredAt,
                            String centerTz,
                            String reference,
                            UUID lastEventId,
                            long version) {
}
