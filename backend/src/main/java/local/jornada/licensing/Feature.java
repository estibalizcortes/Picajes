package local.jornada.licensing;

import java.util.Set;

/**
 * Funcionalidades licenciables. Las ESENCIALES (fichaje, historial, correcciones,
 * exportacion legal y quiosco basico) estan en todos los planes y NO se bloquean por
 * impago: la empresa debe poder cumplir su obligacion de registro (spec §7, §10).
 */
public enum Feature {
    FICHAJE(true), HISTORIAL(true), CORRECCIONES(true), EXPORT_LEGAL(true), QUIOSCO(true),
    TURNOS(false), VACACIONES(false), BOLSA(false), INFORMES_AVANZADOS(false),
    ROLES_PERSONALIZADOS(false), MULTICENTRO_AVANZADO(false), INFORMES_AGREGADOS(false);

    public static final Set<Feature> ESSENTIAL = Set.of(FICHAJE, HISTORIAL, CORRECCIONES, EXPORT_LEGAL, QUIOSCO);

    private final boolean essential;

    Feature(boolean essential) {
        this.essential = essential;
    }

    public boolean essential() {
        return essential;
    }
}
