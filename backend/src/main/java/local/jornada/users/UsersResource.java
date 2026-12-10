package local.jornada.users;

import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import local.jornada.common.Guard;
import local.jornada.common.Page;
import local.jornada.users.UsersDtos.*;

import java.util.UUID;

@Path("/api")
@Produces(MediaType.APPLICATION_JSON)
public class UsersResource {

    @Inject
    Guard guard;

    @Inject
    UsersService service;

    @GET
    @Path("/users")
    public Page<UserView> users(@QueryParam("q") String q, @QueryParam("page") Integer page,
                                @QueryParam("size") Integer size) {
        return service.list(guard.ctx(), q, page, size);
    }

    @POST
    @Path("/employees/{id}/account")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response workerAccount(@PathParam("id") UUID employeeId, @Valid WorkerAccount in) {
        return Response.status(201).entity(service.createWorkerAccount(guard.ctx(), employeeId,
                in == null ? null : in.email())).build();
    }

    @POST
    @Path("/users")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response invite(@Valid InviteUser in) {
        return Response.status(201).entity(service.inviteUser(guard.ctx(), in)).build();
    }

    @POST
    @Path("/users/{membershipId}/roles")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response grant(@PathParam("membershipId") UUID membershipId, @Valid RoleGrant in) {
        return Response.status(201).entity(service.grantRole(guard.ctx(), membershipId, in)).build();
    }

    @DELETE
    @Path("/roles/{id}")
    public Response revokeRole(@PathParam("id") UUID id) {
        service.revokeRole(guard.ctx(), id);
        return Response.noContent().build();
    }

    @POST
    @Path("/users/{membershipId}/revoke")
    public Response revokeMembership(@PathParam("membershipId") UUID membershipId) {
        service.revokeMembership(guard.ctx(), membershipId);
        return Response.noContent().build();
    }

    @POST
    @Path("/users/{membershipId}/reset-credentials")
    public CredentialReset reset(@PathParam("membershipId") UUID membershipId) {
        return service.resetCredentials(guard.ctx(), membershipId);
    }
}
