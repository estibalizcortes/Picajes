package local.jornada.common;

/** No hay proveedor OIDC configurado: la fase de identidad esta bloqueada. */
public class IdentityNotConfiguredException extends RuntimeException {

    public IdentityNotConfiguredException() {
        super("proveedor de identidad OIDC no configurado");
    }
}
