package local.jornada.attendance;

/** Fichaje rechazado por reglas de dominio previas al estado (403/404/422). */
public class PunchRejectedException extends RuntimeException {

    private final String code;

    public PunchRejectedException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
