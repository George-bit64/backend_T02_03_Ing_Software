package ec.edu.ups.sgrh.config;

import org.springframework.security.core.AuthenticationException;

/**
 * No se pudo consultar en la base al usuario del token. Es un fallo del servidor (500), no del token.
 * No extiende {@code AuthenticationServiceException} porque Spring Security la relanza y, por A-02, el
 * cliente recibiría un 401.
 */
class UsuarioNoVerificableException extends AuthenticationException {

    UsuarioNoVerificableException(Throwable causa) {
        super("No se pudo comprobar el usuario del token", causa);
    }
}
