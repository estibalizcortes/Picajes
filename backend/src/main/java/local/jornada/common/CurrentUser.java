package local.jornada.common;

import local.jornada.authz.AuthContext;

/**
 * Contexto de autorizacion de la peticion, resuelto SIEMPRE en servidor a partir
 * de la sesion del BFF y de la base de datos de aplicacion. Nunca se leen roles
 * ni tenant del navegador (spec §2).
 */
public interface CurrentUser {

    AuthContext require();
}
