package local.jornada.common;

import jakarta.inject.Inject;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import local.jornada.attendance.AttendanceConflictException;
import local.jornada.attendance.PunchRejectedException;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Map;

/**
 * Traduccion de errores a respuestas estables (spec §11). Nunca se devuelve un
 * stack trace, una entidad de persistencia ni informacion que confirme la
 * existencia de un recurso ajeno.
 */
public final class ErrorMappers {

    private static final Logger LOG = Logger.getLogger(ErrorMappers.class);

    private ErrorMappers() {
    }

    @Provider
    public static class Conflict implements ExceptionMapper<AttendanceConflictException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(AttendanceConflictException e) {
            Map<String, Object> details = e.currentState() == null
                    ? Map.of()
                    : Map.of("estadoActual", e.currentState().name());
            ApiError error = new ApiError(e.code(), e.getMessage(), correlation.value(),
                    details, List.of());
            return Response.status(Response.Status.CONFLICT).entity(error).build();
        }
    }

    @Provider
    public static class Rejected implements ExceptionMapper<PunchRejectedException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(PunchRejectedException e) {
            // Recurso ajeno o inexistente: 404 generico, sin confirmar existencia.
            int status = "NO_ENCONTRADO".equals(e.code()) ? 404 : 422;
            return Response.status(status)
                    .entity(ApiError.of(e.code(), e.getMessage(), correlation.value()))
                    .build();
        }
    }

    @Provider
    public static class IdentityBlocked implements ExceptionMapper<IdentityNotConfiguredException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(IdentityNotConfiguredException e) {
            return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .entity(ApiError.of("IDENTIDAD_NO_CONFIGURADA",
                            "la autenticacion OIDC no esta configurada en este entorno",
                            correlation.value()))
                    .build();
        }
    }

    @Provider
    public static class Api implements ExceptionMapper<ApiException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(ApiException e) {
            return Response.status(e.status())
                    .entity(ApiError.of(e.code(), e.getMessage(), correlation.value()))
                    .build();
        }
    }

    @Provider
    public static class Validation implements ExceptionMapper<ConstraintViolationException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(ConstraintViolationException e) {
            // Solo el nombre del campo y un codigo: nunca el valor rechazado (puede ser personal).
            List<ApiError.FieldError> fields = e.getConstraintViolations().stream()
                    .map(v -> new ApiError.FieldError(fieldOf(v), v.getMessage()))
                    .sorted(java.util.Comparator.comparing(ApiError.FieldError::field))
                    .toList();
            return Response.status(400)
                    .entity(new ApiError("VALIDACION", "hay campos no validos", correlation.value(),
                            Map.of(), fields))
                    .build();
        }

        private static String fieldOf(ConstraintViolation<?> v) {
            String path = v.getPropertyPath().toString();
            int dot = path.lastIndexOf('.');
            return dot < 0 ? path : path.substring(dot + 1);
        }
    }

    @Provider
    public static class Unexpected implements ExceptionMapper<RuntimeException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(RuntimeException e) {
            // Errores HTTP normales (404 de ruta, 405, 415...) no son fallos internos.
            if (e instanceof WebApplicationException web) {
                int status = web.getResponse().getStatus();
                return Response.status(status)
                        .entity(ApiError.of("HTTP_" + status, "peticion no valida", correlation.value()))
                        .build();
            }
            LOG.errorf(e, "error inesperado correlationId=%s", correlation.value());
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity(ApiError.of("ERROR_INTERNO", "error interno", correlation.value()))
                    .build();
        }
    }
}
