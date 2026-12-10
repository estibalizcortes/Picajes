package local.jornada.licensing;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.common.Sql;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reglas de licencia (spec §7). Calculo puro del estado efectivo + comprobaciones de
 * cupo con bloqueo transaccional del tenant (LIC-01).
 *
 * <p>Principios que no se negocian:
 * <ul>
 *   <li>el estado efectivo se calcula en servidor con el reloj inyectable;</li>
 *   <li>una empresa NUNCA pierde la capacidad de fichar, consultar y exportar sus
 *       registros por impago (solo por cierre acordado y entregado);</li>
 *   <li>un downgrade con exceso bloquea ALTAS, no da de baja a nadie ni impide fichar.</li>
 * </ul>
 */
@ApplicationScoped
public class LicenseService {

    /** Dias naturales de gracia tras el vencimiento (spec §7). */
    public static final int GRACE_DAYS = 15;

    @Inject
    ObjectMapper json;

    private record Row(String planCode, int maxEmployees, int maxCenters, int maxTerminals,
                       String modulesJson, SubscriptionStatus stored, LocalDate trialEnd,
                       LocalDate periodEnd, LocalDate graceEnd, LocalDate cancelledOn,
                       boolean handover) {
    }

    /** Derechos de la empresa del contexto de la conexion, o vacio si no tiene suscripcion. */
    public Optional<Entitlements> entitlements(Connection c, UUID tenantId, LocalDate today)
            throws SQLException {
        Optional<Row> row = Sql.one(c,
                "select p.code, pv.max_active_employees, pv.max_active_centers,"
                        + " pv.max_terminals_per_center, pv.modules::text, s.status, s.trial_end_on,"
                        + " s.period_end_on, s.grace_end_on, s.cancelled_on, s.handover_confirmed"
                        + " from subscription s"
                        + " join plan_version pv on pv.id = s.plan_version_id"
                        + " join plan p on p.id = pv.plan_id"
                        + " where s.tenant_id = ?",
                rs -> new Row(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4),
                        rs.getString(5), SubscriptionStatus.valueOf(rs.getString(6)),
                        rs.getObject(7, LocalDate.class), rs.getObject(8, LocalDate.class),
                        rs.getObject(9, LocalDate.class), rs.getObject(10, LocalDate.class),
                        rs.getBoolean(11)),
                tenantId);
        return row.map(r -> toEntitlements(r, today));
    }

    private Entitlements toEntitlements(Row r, LocalDate today) {
        LocalDate until = r.stored() == SubscriptionStatus.TRIAL ? r.trialEnd() : r.periodEnd();
        SubscriptionStatus effective = effectiveStatus(r.stored(), r.trialEnd(), r.periodEnd(),
                r.graceEnd(), r.cancelledOn(), r.handover(), today);
        LocalDate graceUntil = r.graceEnd() != null ? r.graceEnd()
                : until == null ? null : until.plusDays(GRACE_DAYS);
        return new Entitlements(effective, r.stored(), r.planCode(), r.maxEmployees(), r.maxCenters(),
                r.maxTerminals(), parseModules(r.modulesJson()), until, graceUntil);
    }

    /**
     * Estado efectivo. Funcion pura para poder probar todas las transiciones con
     * fechas arbitrarias (LIC-04, LIC-05, LIC-06).
     */
    public static SubscriptionStatus effectiveStatus(SubscriptionStatus stored, LocalDate trialEnd,
                                                     LocalDate periodEnd, LocalDate graceEnd,
                                                     LocalDate cancelledOn, boolean handover,
                                                     LocalDate today) {
        return switch (stored) {
            case TRIAL -> afterDeadline(SubscriptionStatus.TRIAL, trialEnd, graceEnd, today);
            case ACTIVE -> afterDeadline(SubscriptionStatus.ACTIVE, periodEnd, graceEnd, today);
            case GRACE -> graceEnd != null && !today.isAfter(graceEnd)
                    ? SubscriptionStatus.GRACE : SubscriptionStatus.RESTRICTED;
            case RESTRICTED -> SubscriptionStatus.RESTRICTED;
            case CANCELLED -> {
                if (cancelledOn == null || today.isBefore(cancelledOn)) {
                    // Operativa hasta la fecha acordada.
                    yield SubscriptionStatus.ACTIVE;
                }
                // Sin entrega confirmada el servicio NO se cierra solo: queda RESTRICTED.
                yield handover ? SubscriptionStatus.CANCELLED : SubscriptionStatus.RESTRICTED;
            }
        };
    }

    private static SubscriptionStatus afterDeadline(SubscriptionStatus current, LocalDate deadline,
                                                    LocalDate storedGraceEnd, LocalDate today) {
        if (deadline == null || !today.isAfter(deadline)) {
            return current;
        }
        LocalDate graceEnd = storedGraceEnd != null ? storedGraceEnd : deadline.plusDays(GRACE_DAYS);
        return !today.isAfter(graceEnd) ? SubscriptionStatus.GRACE : SubscriptionStatus.RESTRICTED;
    }

    private Set<Feature> parseModules(String modulesJson) {
        Set<Feature> out = EnumSet.noneOf(Feature.class);
        try {
            for (String name : (List<String>) json.readerForListOf(String.class).readValue(modulesJson)) {
                try {
                    out.add(Feature.valueOf(name));
                } catch (IllegalArgumentException ignored) {
                    // modulo futuro desconocido: no concede nada
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("modulos de plan ilegibles", e);
        }
        out.addAll(Feature.ESSENTIAL);   // lo esencial esta SIEMPRE, aunque el plan no lo liste
        return out;
    }

    // ------------------------------------------------------------ comprobaciones

    /** Serializa las altas y cambios de cupo de UNA empresa durante la transaccion. */
    public void lockTenantQuota(Connection c, UUID tenantId) throws SQLException {
        // La funcion devuelve void: se ejecuta por su efecto (el bloqueo dura hasta el commit).
        Sql.query(c, "select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> Boolean.TRUE,
                "jornada-license:" + tenantId);
    }

    public long activeEmployees(Connection c) throws SQLException {
        return Sql.count(c, "select count(*) from employee where status = 'ACTIVO'");
    }

    /**
     * Comprueba si se pueden dar de alta {@code count} empleados MAS, bajo bloqueo del
     * tenant: dos altas simultaneas para la ultima plaza no pueden pasar las dos.
     */
    public void assertCanAddEmployees(Connection c, UUID tenantId, LocalDate today, int count)
            throws SQLException {
        lockTenantQuota(c, tenantId);
        Entitlements e = entitlements(c, tenantId, today).orElseThrow(() ->
                new LicenseException("SIN_SUSCRIPCION", "la empresa no tiene suscripcion"));
        if (!e.canGrow()) {
            throw new LicenseException("ALTAS_BLOQUEADAS",
                    "la suscripcion esta " + e.status() + ": no se admiten altas nuevas");
        }
        long active = activeEmployees(c);
        if (active + count > e.maxActiveEmployees()) {
            throw new LicenseException("CUPO_EMPLEADOS",
                    "el plan " + e.planCode() + " admite " + e.maxActiveEmployees()
                            + " empleados activos; hay " + active + " y se piden " + count);
        }
    }

    public void assertCanAddCenter(Connection c, UUID tenantId, LocalDate today) throws SQLException {
        lockTenantQuota(c, tenantId);
        Entitlements e = entitlements(c, tenantId, today).orElseThrow(() ->
                new LicenseException("SIN_SUSCRIPCION", "la empresa no tiene suscripcion"));
        if (!e.canGrow()) {
            throw new LicenseException("ALTAS_BLOQUEADAS",
                    "la suscripcion esta " + e.status() + ": no se admiten centros nuevos");
        }
        long active = Sql.count(c, "select count(*) from center where status = 'ACTIVO'");
        if (active + 1 > e.maxActiveCenters()) {
            throw new LicenseException("CUPO_CENTROS",
                    "el plan " + e.planCode() + " admite " + e.maxActiveCenters() + " centros activos");
        }
    }

    /**
     * Funcionalidad NO esencial. Exige que el plan la incluya y que la suscripcion
     * permita crecer; la lectura de lo ya existente se resuelve en cada modulo.
     */
    public void assertFeatureWritable(Connection c, UUID tenantId, LocalDate today, Feature feature)
            throws SQLException {
        Entitlements e = entitlements(c, tenantId, today).orElseThrow(() ->
                new LicenseException("SIN_SUSCRIPCION", "la empresa no tiene suscripcion"));
        if (!e.has(feature)) {
            throw new LicenseException("FUNCION_NO_INCLUIDA",
                    "tu plan " + e.planCode() + " no incluye " + feature);
        }
        if (!feature.essential() && !e.canGrow()) {
            throw new LicenseException("FUNCION_BLOQUEADA",
                    "la suscripcion esta " + e.status() + ": " + feature + " no admite cambios nuevos");
        }
    }

    /** Fichar solo se bloquea con un cierre acordado Y entregado (LIC-05, LIC-06). */
    public void assertCanPunch(Connection c, UUID tenantId, LocalDate today) throws SQLException {
        Optional<Entitlements> e = entitlements(c, tenantId, today);
        if (e.isPresent() && !e.get().canPunch()) {
            throw new LicenseException("SERVICIO_CERRADO",
                    "el servicio esta cerrado por cancelacion acordada; solicita la exportacion de tus registros");
        }
    }
}
