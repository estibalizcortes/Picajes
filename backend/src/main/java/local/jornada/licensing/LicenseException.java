package local.jornada.licensing;

import local.jornada.common.ApiException;

/** Rechazo por licencia: 409 con codigo estable, distinto de un fallo de permisos. */
public class LicenseException extends ApiException {

    public LicenseException(String code, String message) {
        super(409, code, message);
    }
}
