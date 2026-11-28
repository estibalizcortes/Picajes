package local.jornada.attendance;

/** Conflicto de estado, cupo o concurrencia: se traduce a HTTP 409. */
public class AttendanceConflictException extends RuntimeException {

    private final String code;
    private final AttendanceState currentState;

    public AttendanceConflictException(String code, String message, AttendanceState currentState) {
        super(message);
        this.code = code;
        this.currentState = currentState;
    }

    public String code() {
        return code;
    }

    public AttendanceState currentState() {
        return currentState;
    }
}
