package ec.edu.ups.sgrh.exception;

/**
 * Credenciales inválidas, usuario inactivo o cuenta bloqueada. Se traduce a HTTP 401 con el
 * mensaje exacto "Acceso no autorizado" (RF-02). No distingue la causa para no revelar qué
 * usuarios existen.
 */
public class AccesoNoAutorizadoException extends RuntimeException {

    public AccesoNoAutorizadoException() {
        super(MensajesError.ACCESO_NO_AUTORIZADO);
    }
}
