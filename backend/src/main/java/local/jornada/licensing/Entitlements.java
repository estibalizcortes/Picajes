package local.jornada.licensing;

import java.time.LocalDate;
import java.util.Set;

/**
 * Derechos de una empresa en una fecha. {@code status} es el estado EFECTIVO,
 * calculado en servidor con el reloj inyectable; el almacenado puede ir por detras
 * hasta que el job lo sincronice, y nunca se confia en el.
 */
public record Entitlements(SubscriptionStatus status,
                           SubscriptionStatus storedStatus,
                           String planCode,
                           int maxActiveEmployees,
                           int maxActiveCenters,
                           int maxTerminalsPerCenter,
                           Set<Feature> features,
                           LocalDate validUntil,
                           LocalDate graceUntil) {

    public boolean has(Feature feature) {
        return features.contains(feature);
    }

    /** El servicio sigue operativo para fichar (todo salvo CANCELLED ya cerrado). */
    public boolean canPunch() {
        return status != SubscriptionStatus.CANCELLED;
    }

    /** Altas, centros nuevos y funciones no esenciales de escritura. */
    public boolean canGrow() {
        return status == SubscriptionStatus.TRIAL || status == SubscriptionStatus.ACTIVE
                || status == SubscriptionStatus.GRACE;
    }

    /** Dentro de GRACE solo se permiten altas mientras no se supere el cupo. */
    public boolean degraded() {
        return status == SubscriptionStatus.GRACE || status == SubscriptionStatus.RESTRICTED
                || status == SubscriptionStatus.CANCELLED;
    }
}
