package local.jornada.attendance;

/**
 * Maquina de estados del fichaje. Funcion pura: sin reloj, sin BD, sin IO.
 *
 * <p>Reglas exactas de la especificacion §8:
 * <ul>
 *   <li>FUERA + ENTRADA -> TRABAJANDO</li>
 *   <li>TRABAJANDO + INICIO_PAUSA -> PAUSA</li>
 *   <li>PAUSA + FIN_PAUSA -> TRABAJANDO</li>
 *   <li>TRABAJANDO + SALIDA -> FUERA</li>
 *   <li>PAUSA + SALIDA -> FUERA, cerrando la pausa a la hora real de salida
 *       (<b>sin</b> inventar un FIN_PAUSA)</li>
 * </ul>
 * Cualquier otra combinacion se rechaza. No existe autocierre por medianoche,
 * fin de turno, exceso de horas ni desconexion.
 */
public final class AttendanceStateMachine {

    private AttendanceStateMachine() {
    }

    /**
     * Resultado de una transicion valida.
     *
     * @param newState           estado resultante
     * @param closesBreakAtExit  true si la salida cierra una pausa abierta en el
     *                           instante de la propia salida
     */
    public record Transition(AttendanceState newState, boolean closesBreakAtExit) {
    }

    public static Transition apply(AttendanceState current, PunchAction action) {
        return switch (current) {
            case FUERA -> action == PunchAction.ENTRADA
                    ? new Transition(AttendanceState.TRABAJANDO, false)
                    : reject(current, action);
            case TRABAJANDO -> switch (action) {
                case INICIO_PAUSA -> new Transition(AttendanceState.PAUSA, false);
                case SALIDA -> new Transition(AttendanceState.FUERA, false);
                default -> reject(current, action);
            };
            case PAUSA -> switch (action) {
                case FIN_PAUSA -> new Transition(AttendanceState.TRABAJANDO, false);
                case SALIDA -> new Transition(AttendanceState.FUERA, true);
                default -> reject(current, action);
            };
        };
    }

    /** true si la accion es aceptable en el estado dado, sin lanzar excepcion. */
    public static boolean isValid(AttendanceState current, PunchAction action) {
        try {
            apply(current, action);
            return true;
        } catch (InvalidTransitionException e) {
            return false;
        }
    }

    private static Transition reject(AttendanceState current, PunchAction action) {
        throw new InvalidTransitionException(current, action);
    }
}
