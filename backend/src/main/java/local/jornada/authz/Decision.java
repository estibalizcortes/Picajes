package local.jornada.authz;

/** Resultado de una comprobacion de autorizacion. */
public record Decision(boolean allowed, ScopeType effectiveScope, String denyReason) {

    public static Decision allow(ScopeType scope) {
        return new Decision(true, scope, null);
    }

    public static Decision deny(String reason) {
        return new Decision(false, null, reason);
    }
}
