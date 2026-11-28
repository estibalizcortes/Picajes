package local.jornada.authz;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Objeto al que se quiere acceder, con la pertenencia HISTORICA del empleado en
 * la fecha del registro consultado. Un cambio de centro no concede acceso
 * retroactivo al anterior ni retira el del periodo en que si pertenecia (§5).
 *
 * @param employeeId empleado afectado, o null si la accion no es sobre una persona
 * @param centerIds  centros a los que pertenecia el objetivo en {@code onDate}
 * @param teamIds    equipos a los que pertenecia el objetivo en {@code onDate}
 * @param onDate     fecha laboral del registro consultado
 */
public record Target(UUID employeeId, Set<UUID> centerIds, Set<UUID> teamIds, LocalDate onDate) {

    public static Target self(UUID employeeId, LocalDate onDate) {
        return new Target(employeeId, Set.of(), Set.of(), onDate);
    }

    public static Target tenantWide(LocalDate onDate) {
        return new Target(null, Set.of(), Set.of(), onDate);
    }
}
