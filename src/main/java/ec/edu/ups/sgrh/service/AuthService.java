package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.LoginRequest;
import ec.edu.ups.sgrh.response.LoginResponse;

/**
 * Inicio de sesión (RF-01, RF-02, RNF-04).
 */
public interface AuthService {

    /**
     * Valida las credenciales y emite un JWT de 8 horas. Un usuario inactivo o bloqueado (5 intentos
     * fallidos) no inicia sesión. Cualquier rechazo lanza {@code AccesoNoAutorizadoException}.
     */
    LoginResponse login(LoginRequest request);
}
