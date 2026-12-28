package ec.edu.ups.sgrh.integration;

/**
 * Correo de texto sin formato para un solo destinatario.
 */
public record MensajeCorreo(String destinatario, String asunto, String texto) {

    /** Sin ningún dato: todos son del cliente (RNF-07). */
    @Override
    public String toString() {
        return "MensajeCorreo{}";
    }
}
