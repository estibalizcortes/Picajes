package local.jornada.workforce;

import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import local.jornada.authz.AuthContext;
import local.jornada.common.Guard;
import local.jornada.common.Page;
import local.jornada.workforce.WorkforceDtos.*;

import java.util.List;
import java.util.UUID;

/** API de personal. Cada metodo obtiene el contexto del Guard; los permisos los aplica el servicio. */
@Path("/api")
@Produces(MediaType.APPLICATION_JSON)
public class WorkforceResource {

    @Inject
    Guard guard;

    @Inject
    WorkforceService service;

    @Inject
    EmployeeImportService importer;

    // ----------------------------------------------------------------- centros
    @GET
    @Path("/centers")
    public List<CenterView> centers(@QueryParam("includeArchived") @DefaultValue("false") boolean archived) {
        return service.listCenters(guard.ctx(), archived);
    }

    @POST
    @Path("/centers")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response createCenter(@Valid CenterCreate in) {
        return Response.status(201).entity(service.createCenter(guard.ctx(), in)).build();
    }

    @PUT
    @Path("/centers/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public CenterView updateCenter(@PathParam("id") UUID id, @Valid CenterUpdate in) {
        return service.updateCenter(guard.ctx(), id, in);
    }

    @POST
    @Path("/centers/{id}/archive")
    public CenterView archiveCenter(@PathParam("id") UUID id) {
        return service.archiveCenter(guard.ctx(), id);
    }

    // ----------------------------------------------------------------- equipos
    @GET
    @Path("/teams")
    public List<TeamView> teams(@QueryParam("centerId") UUID centerId) {
        return service.listTeams(guard.ctx(), centerId);
    }

    @POST
    @Path("/teams")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response createTeam(@Valid TeamCreate in) {
        return Response.status(201).entity(service.createTeam(guard.ctx(), in)).build();
    }

    // --------------------------------------------------------------- empleados
    @GET
    @Path("/employees")
    public Page<EmployeeSummary> employees(@QueryParam("q") String q, @QueryParam("status") String status,
                                           @QueryParam("centerId") UUID centerId,
                                           @QueryParam("teamId") UUID teamId,
                                           @QueryParam("page") Integer page, @QueryParam("size") Integer size) {
        return service.listEmployees(guard.ctx(), q, status, centerId, teamId, page, size);
    }

    @GET
    @Path("/employees/{id}")
    public EmployeeDetail employee(@PathParam("id") UUID id) {
        return service.getEmployee(guard.ctx(), id);
    }

    @POST
    @Path("/employees")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response hire(@Valid EmployeeCreate in) {
        return Response.status(201).entity(service.createEmployee(guard.ctx(), in)).build();
    }

    @POST
    @Path("/employees/{id}/terminate")
    @Consumes(MediaType.APPLICATION_JSON)
    public EmployeeSummary terminate(@PathParam("id") UUID id, @Valid Terminate in) {
        return service.terminate(guard.ctx(), id, in);
    }

    @POST
    @Path("/employees/{id}/rehire")
    @Consumes(MediaType.APPLICATION_JSON)
    public EmployeeSummary rehire(@PathParam("id") UUID id, @Valid Rehire in) {
        return service.rehire(guard.ctx(), id, in);
    }

    @POST
    @Path("/employees/{id}/transfer")
    @Consumes(MediaType.APPLICATION_JSON)
    public EmployeeSummary transfer(@PathParam("id") UUID id, @Valid Transfer in) {
        return service.transfer(guard.ctx(), id, in);
    }

    @POST
    @Path("/employees/import/preview")
    @Consumes({"text/csv", MediaType.TEXT_PLAIN})
    public ImportPreview importPreview(String csv) {
        AuthContext ctx = guard.ctx();
        return importer.preview(ctx, csv);
    }

    @POST
    @Path("/employees/import")
    @Consumes({"text/csv", MediaType.TEXT_PLAIN})
    public Response importConfirm(String csv) {
        return Response.status(201).entity(importer.confirm(guard.ctx(), csv)).build();
    }
}
