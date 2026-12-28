package ec.edu.ups.sgrh.integration;

/**
 * Falta el servidor SMTP o el remitente. El envío cuenta como fallido.
 */
public class CorreoNoConfiguradoException extends RuntimeException {

    public CorreoNoConfiguradoException() {
        super("Falta configurar SGRH_SMTP_SERVIDOR o SGRH_SMTP_REMITENTE");
    }
}
