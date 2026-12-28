package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.request.LoginRequest;
import ec.edu.ups.sgrh.response.LoginResponse;

import java.util.Optional;
import java.util.UUID;

/**
 * Inicio de sesión (RF-01, RF-02, RNF-04).
 */
public interface AuthService {

    /**
     * Valida las credenciales y emite un JWT de 8 horas. Un usuario inactivo o bloqueado (5 intentos
     * fallidos) no inicia sesión. Cualquier rechazo lanza {@code AccesoNoAutorizadoException}.
     */
    LoginResponse login(LoginRequest request);

    /**
     * Perfil actual de un usuario que ya inició sesión, o vacío si no existe o está inactivo (A-05).
     * No mira el bloqueo por intentos fallidos: si cerrara sesiones, cualquiera que conozca un nombre
     * de usuario podría expulsarlo.
     */
    Optional<Perfil> perfilActual(UUID usuarioId);
}
