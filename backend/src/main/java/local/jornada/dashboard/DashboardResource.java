package local.jornada.dashboard;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import local.jornada.common.Guard;

@Path("/api")
@Produces(MediaType.APPLICATION_JSON)
public class DashboardResource {

    @Inject
    Guard guard;

    @Inject
    DashboardService service;

    @GET
    @Path("/dashboard")
    public DashboardService.DashboardView dashboard() {
        return service.dashboard(guard.ctx());
    }

    @GET
    @Path("/subscription")
    public DashboardService.SubscriptionView subscription() {
        return service.subscription(guard.ctx());
    }
}
