package local.jornada.common;

import jakarta.inject.Inject;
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
    public static class Unexpected implements ExceptionMapper<RuntimeException> {

        @Inject
        CorrelationIdFilter.Holder correlation;

        @Override
        public Response toResponse(RuntimeException e) {
            LOG.errorf(e, "error inesperado correlationId=%s", correlation.value());
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity(ApiError.of("ERROR_INTERNO", "error interno", correlation.value()))
                    .build();
        }
    }
}
