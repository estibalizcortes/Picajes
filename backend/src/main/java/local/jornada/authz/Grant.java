package local.jornada.authz;

/**
 * Concesion de un permiso a un rol.
 *
 * @param scope               ambito maximo; nunca se amplia
 * @param requiresDelegation  el asterisco de la matriz: exige delegacion
 *                            explicita registrada (approval_delegation)
 * @param requiresLinkedEmployee exige empleado vinculado y activo
 * @param requiresStepUp      exige reautenticacion reforzada
 */
public record Grant(ScopeType scope,
                    boolean requiresDelegation,
                    boolean requiresLinkedEmployee,
                    boolean requiresStepUp) {

    public static Grant of(ScopeType scope) {
        return new Grant(scope, false, false, false);
    }

    public static Grant delegated(ScopeType scope) {
        return new Grant(scope, true, false, false);
    }

    public static Grant own() {
        return new Grant(ScopeType.P, false, true, false);
    }
}
