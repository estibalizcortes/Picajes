package local.jornada.common;

/** Error de API con estado HTTP y codigo estable. Se traduce al formato ApiError. */
public class ApiException extends RuntimeException {

    private final int status;
    private final String code;

    public ApiException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static ApiException unauthenticated() {
        return new ApiException(401, "NO_AUTENTICADO", "sesion no iniciada o caducada");
    }

    /** Mensaje deliberadamente generico: no confirma si el tenant o recurso existe. */
    public static ApiException forbidden() {
        return new ApiException(403, "SIN_ACCESO", "no tienes acceso a este recurso");
    }

    public static ApiException notFound() {
        return new ApiException(404, "NO_ENCONTRADO", "recurso no disponible");
    }

    public static ApiException badRequest(String code, String message) {
        return new ApiException(400, code, message);
    }
}
