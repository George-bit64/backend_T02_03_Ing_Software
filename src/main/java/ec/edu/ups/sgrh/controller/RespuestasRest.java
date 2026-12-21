package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.response.ResponseRest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Utilidades HTTP comunes de los controllers: arma el envoltorio {@code XResponseRest} y obtiene
 * el id del usuario autenticado desde el claim {@code sub} del JWT.
 */
final class RespuestasRest {

    private RespuestasRest() {
    }

    static <T, R extends ResponseRest<T>> R con(Supplier<R> fabrica, T dato) {
        R respuesta = fabrica.get();
        respuesta.agregarDato(dato);
        return respuesta;
    }

    static <T, R extends ResponseRest<T>> R con(Supplier<R> fabrica, Collection<T> datos) {
        R respuesta = fabrica.get();
        respuesta.setData(datos.stream().toList());
        return respuesta;
    }

    static UUID idUsuario(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
