package local.jornada.attendance;

import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import local.jornada.authz.AuthContext;
import local.jornada.authz.AuthorizationService;
import local.jornada.authz.Decision;
import local.jornada.authz.Permission;
import local.jornada.authz.Target;
import local.jornada.common.ApiError;
import local.jornada.common.CorrelationIdFilter;
import local.jornada.common.CurrentUser;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Registro de fichaje. El canal WEB solo admite el propio empleado: un
 * {@code employeeId} ajeno se rechaza aunque el permiso exista (spec §8).
 */
@Path("/api/attendance")
public class AttendanceResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    AuthorizationService authorization;

    @Inject
    AttendanceService attendance;

    @Inject
    Clock clock;

    @Inject
    CorrelationIdFilter.Holder correlation;

    @POST
    @Path("/events")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response punch(@Valid PunchRequest request) {
        AuthContext ctx = currentUser.require();

        if (request.source() == PunchRequest.PunchSource.WEB
                && !request.employeeId().equals(ctx.employeeId())) {
            // No se confirma si el empleado ajeno existe.
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(ApiError.of("NO_ENCONTRADO", "recurso no disponible",
                            correlation.value()))
                    .build();
        }

        Target target = Target.self(request.employeeId(), LocalDate.now(clock));
        Decision decision = authorization.authorize(ctx, Permission.ATTENDANCE_PUNCH, target);
        if (!decision.allowed()) {
            return Response.status(Response.Status.FORBIDDEN)
                    .entity(ApiError.of("SIN_PERMISO", decision.denyReason(), correlation.value()))
                    .build();
        }

        PunchResponse response = attendance.punch(ctx.tenantId(), ctx.identityId(), null, request);
        return Response.status(Response.Status.CREATED).entity(response).build();
    }
}
