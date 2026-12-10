package local.jornada.identity;

import java.util.UUID;

/** Identidad de aplicacion. Tabla global: no lleva tenant. */
public record IdentityRecord(UUID id, String username, boolean mfaEnrolled, String status) {

    public boolean active() {
        return "ACTIVA".equals(status);
    }
}
