package local.jornada.publicapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.vertx.ext.web.RoutingContext;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import local.jornada.common.RateLimiter;
import local.jornada.common.Sql;
import local.jornada.tenancy.TenantTx;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Landing comercial privada: planes y solicitud de demostracion. Rutas publicas (lista
 * blanca de ApiAuthFilter) que solo tocan tablas GLOBALES; nunca datos de una empresa.
 */
@Path("/api/public")
@Produces(MediaType.APPLICATION_JSON)
public class PublicResource {

    public record PlanView(String code, String name, long priceCents, int maxEmployees, int maxCenters,
                           int maxTerminalsPerCenter, List<String> features) {
    }

    public record DemoRequest(@NotBlank @Size(max = 160) String company,
                              @NotBlank @Size(max = 120) String contactName,
                              @NotBlank @Email @Size(max = 160) String email,
                              @Size(max = 1000) String notes,
                              @AssertTrue(message = "ACEPTA_EL_AVISO") boolean consent) {
    }

    @Inject
    TenantTx tx;

    @Inject
    ObjectMapper json;

    @Inject
    RateLimiter limiter;

    @Inject
    Clock clock;

    @Inject
    RoutingContext routing;

    /** Ultima version vigente de cada plan. Precios sin IVA, en centimos. */
    @GET
    @Path("/plans")
    public List<PlanView> plans() {
        return tx.platform(c -> Sql.query(c,
                "select distinct on (p.id) p.code, p.name, pv.price_cents, pv.max_active_employees,"
                        + " pv.max_active_centers, pv.max_terminals_per_center, pv.modules::text"
                        + " from plan p join plan_version pv on pv.plan_id = p.id"
                        + " where pv.effective_from <= current_date order by p.id, pv.version_no desc",
                rs -> new PlanView(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getInt(4), rs.getInt(5),
                        rs.getInt(6), modules(rs.getString(7))))
                .stream().sorted(java.util.Comparator.comparingLong(PlanView::priceCents)).toList());
    }

    private List<String> modules(String raw) throws java.sql.SQLException {
        try {
            return json.readerForListOf(String.class).readValue(raw);
        } catch (Exception e) {
            throw new java.sql.SQLException("modulos ilegibles", e);
        }
    }

    /** Genera un lead local; no hay registro publico autoservicio (spec §6.6). */
    @POST
    @Path("/demo-request")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response demoRequest(@Valid DemoRequest in) {
        String ip = routing.request().remoteAddress() == null ? "?" : routing.request().remoteAddress().host();
        limiter.check(clock, "lead:" + ip, 5, 3600);
        tx.platform(c -> Sql.update(c, "insert into commercial_lead (id, company_name, contact_name, contact_email, notes)"
                        + " values (?, ?, ?, ?, ?)", UUID.randomUUID(), in.company().trim(), in.contactName().trim(),
                in.email().trim(), in.notes() == null ? null : in.notes().trim()));
        return Response.status(201).entity(java.util.Map.of("ok", true)).build();
    }
}
