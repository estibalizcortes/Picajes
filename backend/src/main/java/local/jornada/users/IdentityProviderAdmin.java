package local.jornada.users;

import java.util.Optional;

/**
 * Administracion de usuarios en el proveedor de identidad. Interfaz propia para que el
 * dominio no dependa de Keycloak y las pruebas puedan sustituirlo.
 */
public interface IdentityProviderAdmin {

    /** Crea el usuario con contrasena TEMPORAL y las acciones obligatorias indicadas. */
    void createUser(String username, String displayName, String email, String temporaryPassword,
                    boolean requireTotp);

    /** Restablece a una contrasena temporal y obliga a cambiarla en el siguiente acceso. */
    void resetPassword(String username, String temporaryPassword);

    Optional<String> findSubject(String username);

    /** Cierra las sesiones vivas del usuario en el proveedor. */
    void logoutUser(String username);
}
