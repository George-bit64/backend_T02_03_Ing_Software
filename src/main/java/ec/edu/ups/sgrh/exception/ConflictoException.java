package ec.edu.ups.sgrh.exception;

/**
 * Conflicto con el estado actual: duplicados, habitación no disponible o un estado que no
 * permite la operación. Se traduce a HTTP 409.
 */
public class ConflictoException extends RuntimeException {

    private final String campo;

    public ConflictoException(String mensaje) {
        this(mensaje, null);
    }

    public ConflictoException(String mensaje, String campo) {
        super(mensaje);
        this.campo = campo;
    }

    public String getCampo() {
        return campo;
    }
}
