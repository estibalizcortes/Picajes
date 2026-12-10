package local.jornada.dashboard;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.authz.AuthContext;
import local.jornada.authz.Permission;
import local.jornada.authz.ScopeSet;
import local.jornada.authz.SqlFragment;
import local.jornada.common.Access;
import local.jornada.common.Sql;
import local.jornada.licensing.Entitlements;
import local.jornada.licensing.LicenseService;
import local.jornada.tenancy.TenantTx;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Indicadores del panel y vista de suscripcion. Solo datos dentro del ambito del usuario. */
@ApplicationScoped
public class DashboardService {

    public record DashboardView(Instant computedAt, long activeEmployees, long working, long onBreak,
                                long anomalousOpen, int openThresholdHours, long pendingRequests,
                                String licenseStatus, String licenseWarning) {
    }

    public record SubscriptionView(String planCode, String status, String storedStatus, LocalDate validUntil,
                                   LocalDate graceUntil, int maxEmployees, long activeEmployees, int maxCenters,
                                   long activeCenters, int maxTerminalsPerCenter, List<String> features,
                                   String message) {
    }

    @Inject
    TenantTx tx;

    @Inject
    Access access;

    @Inject
    LicenseService licenses;

    @Inject
    Clock clock;

    @ConfigProperty(name = "jornada.attendance.open-threshold-hours", defaultValue = "16")
    int thresholdHours;

    public DashboardView dashboard(AuthContext ctx) {
        access.require(ctx, Permission.STATS_READ);
        ScopeSet scope = access.scopes(ctx, Permission.STATS_READ);
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock);
        boolean mayLicense = !access.scopes(ctx, Permission.SUBSCRIPTION_READ).isEmpty();
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            SqlFragment f = scope.employees("e.id", today);
            List<Object> params = new ArrayList<>();
            params.add(now.minusSeconds(thresholdHours * 3600L));
            params.addAll(f.params());
            long[] n = Sql.one(c, "select count(*) filter (where e.status = 'ACTIVO'),"
                            + " count(*) filter (where s.state = 'TRABAJANDO'),"
                            + " count(*) filter (where s.state = 'PAUSA'),"
                            + " count(*) filter (where s.state <> 'FUERA' and s.last_event_at < ?)"
                            + " from employee e left join employee_attendance_state s on s.employee_id = e.id"
                            + " where " + f.sql(),
                    rs -> new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)},
                    params.toArray()).orElse(new long[4]);
            String status = null;
            String warning = null;
            if (mayLicense) {
                Entitlements e = licenses.entitlements(c, ctx.tenantId(), today).orElse(null);
                if (e != null) {
                    status = e.status().name();
                    warning = switch (e.status()) {
                        case GRACE -> "Tu suscripcion ha vencido. Hasta el " + e.graceUntil()
                                + " puedes seguir trabajando; despues se limitaran las altas y funciones nuevas.";
                        case RESTRICTED -> "Suscripcion restringida: sigues fichando y exportando tus registros, "
                                + "pero no se admiten altas ni funciones nuevas hasta regularizarla.";
                        case CANCELLED -> "Servicio cerrado: solo lectura y exportacion de registros.";
                        default -> null;
                    };
                }
            }
            return new DashboardView(now, n[0], n[1], n[2], n[3], thresholdHours, 0L, status, warning);
        });
    }

    public SubscriptionView subscription(AuthContext ctx) {
        access.require(ctx, Permission.SUBSCRIPTION_READ);
        LocalDate today = LocalDate.now(clock);
        return tx.inTenantAs(ctx.tenantId(), ctx.identityId(), c -> {
            Entitlements e = licenses.entitlements(c, ctx.tenantId(), today)
                    .orElseThrow(() -> new local.jornada.common.ApiException(404, "SIN_SUSCRIPCION",
                            "la empresa no tiene suscripcion"));
            long employees = licenses.activeEmployees(c);
            long centers = Sql.count(c, "select count(*) from center where status = 'ACTIVO'");
            String msg = employees > e.maxActiveEmployees()
                    ? "Hay " + employees + " empleados activos y el plan admite " + e.maxActiveEmployees()
                    + ": no se pueden hacer altas nuevas hasta ajustar el plan. Nadie se da de baja automaticamente."
                    : null;
            return new SubscriptionView(e.planCode(), e.status().name(), e.storedStatus().name(), e.validUntil(),
                    e.graceUntil(), e.maxActiveEmployees(), employees, e.maxActiveCenters(), centers,
                    e.maxTerminalsPerCenter(), e.features().stream().map(Enum::name).sorted().toList(), msg);
        });
    }

    @SuppressWarnings("unused")
    private Set<String> unused() {
        return Set.of();
    }
}
