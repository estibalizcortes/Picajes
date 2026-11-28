package local.jornada.tenancy;

public class TenantAccessException extends RuntimeException {
    public TenantAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
