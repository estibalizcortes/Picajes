package local.jornada.attendance;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import local.jornada.attendance.AttendanceViews.*;
import local.jornada.common.Guard;
import local.jornada.common.Page;

import java.time.LocalDate;
import java.util.UUID;

@Path("/api/attendance")
@Produces(MediaType.APPLICATION_JSON)
public class AttendanceQueryResource {

    @Inject
    Guard guard;

    @Inject
    AttendanceQueryService service;

    @GET
    @Path("/me")
    public MeView me() {
        return service.me(guard.ctx());
    }

    @GET
    @Path("/history")
    public HistoryView history(@QueryParam("employeeId") UUID employeeId, @QueryParam("from") LocalDate from,
                               @QueryParam("to") LocalDate to) {
        return service.history(guard.ctx(), employeeId, from, to);
    }

    @GET
    @Path("/events")
    public Page<EventView> events(@QueryParam("from") LocalDate from, @QueryParam("to") LocalDate to,
                                  @QueryParam("employeeId") UUID employeeId, @QueryParam("centerId") UUID centerId,
                                  @QueryParam("page") Integer page, @QueryParam("size") Integer size) {
        return service.events(guard.ctx(), from, to, employeeId, centerId, page, size);
    }
}
