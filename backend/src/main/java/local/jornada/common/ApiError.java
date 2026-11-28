package local.jornada.common;

import java.util.List;
import java.util.Map;

/**
 * Formato de error estable (spec §11). Nunca incluye stack traces, entidades
 * ORM, datos personales ni metadatos de seguridad.
 */
public record ApiError(String code,
                       String message,
                       String correlationId,
                       Map<String, Object> details,
                       List<FieldError> fieldErrors) {

    public record FieldError(String field, String code) {
    }

    public static ApiError of(String code, String message, String correlationId) {
        return new ApiError(code, message, correlationId, Map.of(), List.of());
    }
}
