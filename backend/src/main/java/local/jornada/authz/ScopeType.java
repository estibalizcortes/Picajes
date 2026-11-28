package local.jornada.authz;

/**
 * Ambitos de la matriz: P propio, E equipo asignado, C centro asignado,
 * T empresa completa, A autorizacion documentada con periodo/centro.
 * ASSIGNED significa "el ambito asignado al usuario, nunca ampliado a T":
 * si no consta asignacion, se deniega (spec §5).
 */
public enum ScopeType {
    P, E, C, T, A, ASSIGNED
}
