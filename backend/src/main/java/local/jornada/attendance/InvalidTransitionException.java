package local.jornada.attendance;

/** Transicion rechazada: se traduce a HTTP 409 con el estado actual. */
public class InvalidTransitionException extends RuntimeException {

    private final AttendanceState currentState;
    private final PunchAction attemptedAction;

    public InvalidTransitionException(AttendanceState currentState, PunchAction attemptedAction) {
        super("Transicion no valida: " + currentState + " + " + attemptedAction);
        this.currentState = currentState;
        this.attemptedAction = attemptedAction;
    }

    public AttendanceState currentState() {
        return currentState;
    }

    public PunchAction attemptedAction() {
        return attemptedAction;
    }
}
