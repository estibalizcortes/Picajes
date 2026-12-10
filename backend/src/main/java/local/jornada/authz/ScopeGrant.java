package local.jornada.authz;

import java.util.UUID;

/** Un ambito concreto del que dispone el usuario para un permiso. */
public record ScopeGrant(ScopeType type, UUID id) {
}
